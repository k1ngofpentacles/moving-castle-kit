package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCrystalAccess;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipe;
import com.leclowndu93150.thaumaturge.content.recipe.crucible.CrucibleRecipeInput;
import dev.movingcastle.thaumichorizons.block.SeroconverterBlockEntity;
import dev.movingcastle.thaumichorizons.blood.SyringeAffinity;
import dev.movingcastle.thaumichorizons.item.InjectionItem;
import dev.movingcastle.thaumichorizons.item.SyringeUtil;
import dev.movingcastle.thaumichorizons.registry.THBlocks;
import dev.movingcastle.thaumichorizons.registry.THDataComponents;
import dev.movingcastle.thaumichorizons.registry.THItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H1 cycle 2: syringes (sampling, blood), injections, the Seroconverter and Shard Transmutation. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsBloodTests {
    private static final String NS = "thaumichorizons";
    private static final String BATCH = "horizons_h1_blood";

    private HorizonsBloodTests() {
    }

    private static ResourceLocation th(String path) {
        return ResourceLocation.fromNamespaceAndPath(NS, path);
    }

    private static Holder<IAspect> aspect(GameTestHelper helper, ResourceKey<IAspect> key) {
        return Aspects.resolve(helper.getLevel(), key);
    }

    private static int index(String aspect) {
        int i = SyringeAffinity.aspects().indexOf(ResourceLocation.fromNamespaceAndPath(aspect.equals("corpus") ? "forbiddenmagic" : "thaumaturge", aspect));
        if (i < 0) {
            throw new GameTestAssertException("aspect " + aspect + " is not in the syringe affinity table");
        }
        return i;
    }

    private static Set<String> effectIds(List<SyringeAffinity.Result> results) {
        Set<String> ids = new HashSet<>();
        results.forEach(r -> ids.add(r.effect().toString()));
        return ids;
    }

    /** A fake player at the south end of the 3x3 arena looking along +z, holding one empty syringe in the main hand. */
    private static ServerPlayer syringeUser(GameTestHelper helper) {
        ServerPlayer player = TestSupport.player(helper, "hz2");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 0.3));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(THItems.WARDED_SYRINGE.get()));
        return player;
    }

    private static Mob target(GameTestHelper helper, EntityType<? extends Mob> type) {
        return helper.spawnWithNoFreeWill(type, 1.5F, 1.0F, 1.7F);
    }

    private static boolean has(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (ItemStack s : player.getInventory().items) {
            if (s.is(item)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- syringes
    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_samples_passive_mob(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = syringeUser(helper);
        Mob cow = target(helper, EntityType.COW);
        if (SyringeUtil.pointedEntity(helper.getLevel(), player, SyringeUtil.REACH) != cow) {
            problems.add("the test cow is not in the syringe's reach: nothing to compare");
        }
        ItemStack syringe = player.getMainHandItem();
        useItem(player, syringe);
        ItemStack sample = ItemStack.EMPTY;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(THItems.BLOOD_SAMPLE.get())) {
                sample = s;
            }
        }
        if (sample.isEmpty()) {
            problems.add("striking a cow with an empty syringe gave no Blood Sample");
        } else {
            var data = sample.get(THDataComponents.CRITTER.get());
            if (data == null || !data.copyTag().getString("id").equals("minecraft:cow")) {
                problems.add("the sample's CRITTER component does not name minecraft:cow: " + data);
            } else if (!data.copyTag().getString("th_name").equals("Cow") || data.contains("UUID") || data.contains("Items")) {
                problems.add("sample tag: th_name/UUID/Items not as designed: " + data.copyTag());
            }
            if (has(player, THItems.BLOOD_SYRINGE.get())) {
                problems.add("a passive mob also gave the player's own blood");
            }
        }
        if (syringe.getCount() != 0) {
            problems.add("the syringe was not used up, count " + syringe.getCount());
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_ignores_hostile_and_villager(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (EntityType<? extends Mob> type : List.of(EntityType.ZOMBIE, EntityType.VILLAGER)) {
            ServerPlayer player = syringeUser(helper);
            Mob mob = target(helper, type);
            if (SyringeUtil.pointedEntity(helper.getLevel(), player, SyringeUtil.REACH) != mob) {
                problems.add(type + " is not in the syringe's reach: nothing to compare");
            }
            ItemStack syringe = player.getMainHandItem();
            useItem(player, syringe);
            if (syringe.getCount() != 1 || has(player, THItems.BLOOD_SAMPLE.get()) || has(player, THItems.BLOOD_SYRINGE.get())) {
                problems.add(type + ": the syringe did something (count " + syringe.getCount() + ")");
            }
            mob.discard();
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void syringe_in_air_gives_own_blood(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = syringeUser(helper);
        ItemStack syringe = player.getMainHandItem();
        useItem(player, syringe);
        if (!has(player, THItems.BLOOD_SYRINGE.get())) {
            problems.add("right-clicking air gave no Blood Syringe");
        }
        if (has(player, THItems.BLOOD_SAMPLE.get())) {
            problems.add("right-clicking air gave a Blood Sample");
        }
        if (syringe.getCount() != 0) {
            problems.add("the syringe was not used up");
        }
        TestSupport.done(helper, problems);
    }

    /** Runs the item's use() as the player and applies nothing else. */
    private static void useItem(ServerPlayer player, ItemStack stack) {
        InteractionResultHolder<ItemStack> r = stack.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        if (r.getObject().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
    }

    // ---------------------------------------------------------------- injections
    @GameTest(template = "empty", batch = BATCH)
    public static void injection_effects_follow_the_table(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        // the research text's examples: 2 Lux -> night vision; 3 Lux -> night vision + blindness; 3 Lux + Instrumentum -> night vision + haste
        Set<String> two = effectIds(SyringeAffinity.compute(List.of(index("lux"), index("lux"))));
        if (!two.equals(Set.of("minecraft:night_vision"))) {
            problems.add("2 lux gave " + two);
        }
        Set<String> three = effectIds(SyringeAffinity.compute(List.of(index("lux"), index("lux"), index("lux"))));
        if (!three.equals(Set.of("minecraft:night_vision", "minecraft:blindness"))) {
            problems.add("3 lux gave " + three);
        }
        Set<String> four = effectIds(SyringeAffinity.compute(List.of(index("lux"), index("lux"), index("lux"), index("instrumentum"))));
        if (!four.equals(Set.of("minecraft:night_vision", "minecraft:haste"))) {
            problems.add("3 lux + instrumentum gave " + four);
        }
        // numbers: 8 victus -> regeneration 48 (amplifier 1, 4800 ticks); instant health is duration 1; victus has only 3 effects
        // (the original would ask for 4 and add a bogus effect 0: not ported). Flesh moved to Corpus, so victus is Life alone.
        List<SyringeAffinity.Result> victus = SyringeAffinity.compute(List.of(index("victus"), index("victus"), index("victus"), index("victus"),
                index("victus"), index("victus"), index("victus"), index("victus")));
        if (victus.size() != 3 || !victus.get(0).effect().toString().equals("minecraft:regeneration") || victus.get(0).amplifier() != 1
                || victus.get(0).duration() != 4800) {
            problems.add("8 victus gave " + victus);
        }
        for (SyringeAffinity.Result r : victus) {
            if (r.effect().toString().equals("minecraft:instant_health") && r.duration() != 1) {
                problems.add("instant health has duration " + r.duration());
            }
        }
        // H6-1: the Horizons potions exist, so auram's Vis Generation is a real effect now
        Set<String> auram = effectIds(SyringeAffinity.compute(List.of(index("auram"), index("auram"))));
        if (!auram.equals(Set.of("thaumichorizons:vis_generation"))) {
            problems.add("2 auram gave " + auram + " instead of Vis Generation");
        }
        TestSupport.done(helper, problems);
    }

    private static ItemStack injection(int... aspectIndices) {
        List<Integer> sel = new ArrayList<>();
        for (int i : aspectIndices) {
            sel.add(i);
        }
        List<MobEffectInstance> effects = new ArrayList<>();
        SyringeAffinity.compute(sel).forEach(r -> effects.add(r.instance()));
        ItemStack stack = new ItemStack(THItems.INJECTION.get());
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(java.util.Optional.empty(), java.util.Optional.of(0x66FF66), effects));
        return stack;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void injection_applies_its_effects(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "hz2i");
        ItemStack stack = injection(index("lux"), index("lux"), index("lux"), index("instrumentum"));
        if (player.hasEffect(MobEffects.NIGHT_VISION)) {
            problems.add("the player had night vision before the injection: nothing to compare");
        }
        stack.getItem().finishUsingItem(stack, helper.getLevel(), player);
        if (!player.hasEffect(MobEffects.NIGHT_VISION) || !player.hasEffect(MobEffects.DIG_SPEED)) {
            problems.add("self-injection did not give night vision and haste: " + player.getActiveEffects());
        }
        if (!stack.isEmpty()) {
            problems.add("the injection was not consumed, count " + stack.getCount());
        }
        if (player.hasEffect(MobEffects.BLINDNESS)) {
            problems.add("self-injection gave blindness (4 essentia give 2 effects)");
        }
        // striking a creature injects it
        Mob cow = target(helper, EntityType.COW);
        ItemStack stab = injection(index("victus"), index("victus"));
        stab.getItem().hurtEnemy(stab, cow, player);
        if (!cow.hasEffect(MobEffects.REGENERATION)) {
            problems.add("striking a cow with a victus injection gave no regeneration");
        }
        if (!stab.isEmpty()) {
            problems.add("the striking injection was not used up");
        }
        TestSupport.done(helper, problems);
    }

    // ---------------------------------------------------------------- Seroconverter
    @GameTest(template = "empty", batch = BATCH)
    public static void seroconverter_fills_an_injection_from_piped_essentia(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, THBlocks.SEROCONVERTER.get());
        SeroconverterBlockEntity be = (SeroconverterBlockEntity) helper.getBlockEntity(pos);
        BlockPos abs = helper.absolutePos(pos);
        List<String> problems = new ArrayList<>();
        int lux = index("lux");
        // slot rules: a blood syringe goes in slot 0 only, outputs are take-only
        if (!be.canPlaceItem(0, new ItemStack(THItems.BLOOD_SYRINGE.get())) || be.canPlaceItem(0, new ItemStack(Items.APPLE))
                || be.canPlaceItem(1, new ItemStack(THItems.BLOOD_SYRINGE.get())) || be.canTakeItemThroughFace(0, ItemStack.EMPTY, Direction.DOWN)) {
            problems.add("slot rules: input slot or take-only outputs wrong");
        }
        be.setItem(0, new ItemStack(THItems.BLOOD_SYRINGE.get(), 2));
        be.select(lux);
        be.select(lux);
        be.setMode(1);
        IEssentiaConduit conduit = helper.getLevel().getCapability(EssentiaCapabilities.CONDUIT, abs, Direction.NORTH);
        if (conduit == null) {
            helper.fail("the Seroconverter has no essentia conduit capability");
            return;
        }
        if (helper.getLevel().getCapability(EssentiaCapabilities.CONDUIT, abs, Direction.UP) != null) {
            problems.add("the top face connects to essentia");
        }
        var luxHolder = aspect(helper, TTAspects.LUX);
        var ignisHolder = aspect(helper, TTAspects.IGNIS);
        if (!be.active() || conduit.pull(Direction.NORTH).strength() <= 0 || !luxHolder.equals(conduit.pull(Direction.NORTH).aspect())) {
            problems.add("the loaded machine does not ask for lux (active " + be.active() + ")");
        }
        if (conduit.insert(ignisHolder, 1, Direction.NORTH, false) != 0) {
            problems.add("the machine took ignis although only lux is selected");
        }
        if (conduit.insert(luxHolder, 1, Direction.NORTH, false) != 1 || be.isDrawn(1)) {
            problems.add("the first lux was not taken, or the second counts as drawn");
        }
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    if (!be.getItem(1).isEmpty()) {
                        throw new GameTestAssertException("the injection came out after only one of two lux");
                    }
                    if (conduit.insert(luxHolder, 1, Direction.NORTH, false) != 1) {
                        problems.add("the second lux was not taken");
                    }
                })
                .thenWaitUntil(() -> {
                    if (be.getItem(1).isEmpty()) {
                        throw new GameTestAssertException("waiting for the injection");
                    }
                })
                .thenExecute(() -> {
                    ItemStack out = be.getItem(1);
                    PotionContents contents = out.get(DataComponents.POTION_CONTENTS);
                    if (!out.is(THItems.INJECTION.get()) || contents == null) {
                        problems.add("the output is not an injection with potion contents: " + out);
                    } else {
                        List<MobEffectInstance> effects = contents.customEffects();
                        if (effects.size() != 1 || !effects.get(0).getEffect().is(MobEffects.NIGHT_VISION.unwrapKey().get())
                                || effects.get(0).getDuration() != 1600) {
                            problems.add("2 lux should give one night vision of 1600 ticks: " + effects);
                        }
                        if (contents.customColor().isEmpty()) {
                            problems.add("the injection has no colour");
                        }
                    }
                    if (be.getItem(0).getCount() != 1) {
                        problems.add("the input syringe stack is " + be.getItem(0).getCount() + ", expected 1 left");
                    }
                    if (be.mode() != 0 || be.active()) {
                        problems.add("single mode did not stop after one injection (mode " + be.mode() + ")");
                    }
                    TestSupport.done(helper, problems);
                });
    }

    // ---------------------------------------------------------------- Shard Transmutation
    /** User decision (H1 cycle 5): colliding original aspects merge per effect by MAX. Motus = max(Motion, Travel); Victus = Life + Flesh. */
    @GameTest(template = "empty", batch = BATCH)
    public static void affinity_collisions_take_the_max(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        var motus = SyringeAffinity.weights(index("motus"));
        // Motion: speed 5, jump 5; Travel (Iter): speed 8, jump 2 -> speed 8, jump 5
        if (motus.getOrDefault(ResourceLocation.parse("minecraft:speed"), 0) != 8 || motus.getOrDefault(ResourceLocation.parse("minecraft:jump_boost"), 0) != 5) {
            problems.add("motus row is " + motus);
        }
        var victus = SyringeAffinity.weights(index("victus"));
        if (victus.containsKey(ResourceLocation.parse("minecraft:saturation")) || victus.getOrDefault(ResourceLocation.parse("minecraft:regeneration"), 0) != 6) {
            problems.add("victus row is " + victus + " (expected regeneration 6 from Life, no saturation: Flesh is Corpus)");
        }
        var corpus = SyringeAffinity.weights(index("corpus"));
        if (corpus.getOrDefault(ResourceLocation.parse("minecraft:saturation"), 0) != 6 || corpus.getOrDefault(ResourceLocation.parse("minecraft:regeneration"), 0) != 2) {
            problems.add("corpus row is " + corpus + " (expected the original's Flesh row: saturation 6, regeneration 2)");
        }
        var desiderium = SyringeAffinity.weights(index("desiderium"));
        if (desiderium.getOrDefault(ResourceLocation.parse("minecraft:saturation"), 0) != 8) {
            problems.add("desiderium saturation is not max(8, 2): " + desiderium);
        }
        TestSupport.done(helper, problems);
    }

    /** H6-1 (J10): the deferred potions exist now, so their aspects are back in the palette (auram, herba, desiderium ...), nothing is deferred. */
    @GameTest(template = "empty", batch = BATCH)
    public static void deferred_only_aspects_are_hidden(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String a : List.of("auram", "herba", "desiderium", "potentia", "praecantatio")) {
            if (!SyringeAffinity.hasEffects(index(a))) {
                problems.add(a + " is still hidden from the palette");
            }
        }
        if (!SyringeAffinity.hasEffects(index("victus")) || !SyringeAffinity.hasEffects(index("praecantatio"))) {
            problems.add("victus or praecantatio lost its effects");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void shard_transmutation_outputs_the_right_crystal(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<ResourceKey<IAspect>> primals = List.of(TTAspects.AER, TTAspects.TERRA, TTAspects.IGNIS, TTAspects.AQUA, TTAspects.ORDO, TTAspects.PERDITIO);
        var recipes = helper.getLevel().getRecipeManager();
        var permutatio = aspect(helper, TTAspects.PERMUTATIO);
        int tested = 0;
        for (ResourceKey<IAspect> target : primals) {
            Holder<IAspect> targetHolder = aspect(helper, target);
            var holder = recipes.byKey(th("crucible/shard_trans_" + target.location().getPath()));
            if (holder.isEmpty() || !(holder.get().value() instanceof CrucibleRecipe recipe)) {
                problems.add("no crucible recipe shard_trans_" + target.location().getPath());
                continue;
            }
            tested++;
            ItemStack result = recipe.rawResult();
            Holder<IAspect> got = EssentiaCrystalAccess.aspect(result);
            if (got == null || !got.equals(targetHolder) || result.getCount() != 1) {
                problems.add(target.location().getPath() + ": the output crystal is " + got);
            }
            AspectList cost = recipe.aspects();
            if (cost.amountOf(targetHolder) != 2 || cost.amountOf(permutatio) != 1) {
                problems.add(target.location().getPath() + ": cost is not 2 of the aspect and 1 permutatio");
            }
            AspectList pot = AspectList.of(new AspectInstance(targetHolder, 2), new AspectInstance(permutatio, 1));
            // H6-1: the catalyst is the Balanced Shard (as the original), no primal crystal stands in for it any more
            ItemStack shard = new ItemStack(dev.movingcastle.thaumichorizons.registry.THMachines.BALANCED_SHARD.get());
            if (!recipe.matches(new CrucibleRecipeInput(shard, pot), helper.getLevel())) {
                problems.add(target.location().getPath() + ": the Balanced Shard is not accepted");
            }
            for (ResourceKey<IAspect> other : primals) {
                ItemStack crystal = EssentiaCrystalAccess.create(aspect(helper, other), 1);
                if (recipe.matches(new CrucibleRecipeInput(crystal, pot), helper.getLevel())) {
                    problems.add(target.location().getPath() + ": a " + other.location().getPath() + " crystal is still accepted as the catalyst");
                }
            }
            if (recipe.matches(new CrucibleRecipeInput(shard, AspectList.of(new AspectInstance(targetHolder, 2))), helper.getLevel())) {
                problems.add(target.location().getPath() + ": it works without permutatio");
            }
        }
        if (tested != 6) {
            problems.add("only " + tested + " of 6 recipes found");
        }
        TestSupport.done(helper, problems);
    }
}
