package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import dev.movingcastle.thaumicconcilium.entity.PrimalArrow;
import dev.movingcastle.thaumicconcilium.entity.PrimalType;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5a, cycle 1: Thaumcraft's primal arrows. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Phase5aTests {
    private Phase5aTests() {
    }

    private static ItemStack crystal(ServerLevel level, String aspect) {
        ItemStack stack = new ItemStack(TTItems.ESSENTIA_CRYSTAL.get());
        ResourceKey<IAspect> key = ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", aspect));
        level.registryAccess().registryOrThrow(IAspect.REGISTRY_KEY).getHolder(key)
                .ifPresent(h -> stack.set(TTDataComponents.CRYSTAL_ASPECT.get(), new AspectInstance(h, 1)));
        return stack;
    }

    private static <T extends net.minecraft.world.entity.Entity> T place(ServerLevel level, EntityType<T> type, Vec3 at) {
        T entity = type.create(level);
        entity.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (entity instanceof net.minecraft.world.entity.Mob mob) {
            mob.setNoAi(true);
        }
        level.addFreshEntity(entity);
        return entity;
    }

    @GameTest(template = "big", timeoutTicks = 400, batch = "phase5a_arrows")
    public static void primal_arrows_effects(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Map<PrimalType, IronGolem> golems = new EnumMap<>(PrimalType.class);
        Map<PrimalType, ArmorStand> stands = new EnumMap<>(PrimalType.class);
        for (PrimalType kind : PrimalType.values()) {
            double z = 1.5 + 2.2 * kind.ordinal();
            stands.put(kind, place(level, EntityType.ARMOR_STAND, helper.absoluteVec(new Vec3(1.5, 2, z))));
            golems.put(kind, place(level, EntityType.IRON_GOLEM, helper.absoluteVec(new Vec3(11.5, 2, z))));
        }
        List<PrimalArrow> arrows = new ArrayList<>();
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    for (PrimalType kind : PrimalType.values()) {
                        ArmorStand stand = stands.get(kind);
                        IronGolem golem = golems.get(kind);
                        Vec3 from = new Vec3(stand.getX(), stand.getEyeY() - 0.1, stand.getZ());
                        Vec3 to = golem.getBoundingBox().getCenter().add(0.0, 0.3, 0.0);
                        Vec3 d = to.subtract(from);
                        arrows.add(PrimalArrow.shoot(level, stand, kind, d.x, d.y, d.z, 1.6F, 0.0F));
                    }
                })
                .thenWaitUntil(() -> {
                    for (IronGolem golem : golems.values()) {
                        if (golem.getArrowCount() <= 0) {
                            throw new net.minecraft.gametest.framework.GameTestAssertException("waiting for every arrow to hit");
                        }
                    }
                })
                .thenExecute(() -> {
                    List<String> problems = new ArrayList<>();
                    Map<PrimalType, Float> loss = new EnumMap<>(PrimalType.class);
                    for (PrimalType kind : PrimalType.values()) {
                        IronGolem g = golems.get(kind);
                        loss.put(kind, g.getMaxHealth() - g.getHealth());
                    }
                    if (arrows.size() != 6) {
                        problems.add("fired " + arrows.size() + " arrows");
                    }
                    for (PrimalType kind : PrimalType.values()) {
                        if (loss.get(kind) <= 0.0F) {
                            problems.add(kind + ": the target took no damage (" + loss.get(kind) + "): nothing to compare");
                        }
                    }
                    if (!(loss.get(PrimalType.TERRA) > loss.get(PrimalType.AQUA) && loss.get(PrimalType.AQUA) > loss.get(PrimalType.ORDO))) {
                        problems.add("damage ratio: terra " + loss.get(PrimalType.TERRA) + " should beat aqua " + loss.get(PrimalType.AQUA)
                                + " which should beat ordo " + loss.get(PrimalType.ORDO));
                    }
                    if (loss.get(PrimalType.PERDITIO) >= loss.get(PrimalType.AQUA)) {
                        problems.add("perditio " + loss.get(PrimalType.PERDITIO) + " should hit softer than aqua " + loss.get(PrimalType.AQUA));
                    }
                    effect(problems, golems.get(PrimalType.AQUA), MobEffects.MOVEMENT_SLOWDOWN, 4, 200, "aqua slowness");
                    effect(problems, golems.get(PrimalType.ORDO), MobEffects.WEAKNESS, 4, 200, "ordo weakness");
                    effect(problems, golems.get(PrimalType.PERDITIO), MobEffects.WITHER, 0, 100, "perditio wither");
                    if (golems.get(PrimalType.IGNIS).getRemainingFireTicks() < 90) {
                        problems.add("ignis: fire ticks " + golems.get(PrimalType.IGNIS).getRemainingFireTicks() + ", expected about 100");
                    }
                    for (PrimalType kind : List.of(PrimalType.AER, PrimalType.AQUA, PrimalType.TERRA, PrimalType.ORDO, PrimalType.PERDITIO)) {
                        if (golems.get(kind).getRemainingFireTicks() > 0) {
                            problems.add(kind + ": set the target alight");
                        }
                    }
                    for (PrimalType kind : List.of(PrimalType.AER, PrimalType.IGNIS, PrimalType.TERRA)) {
                        if (!golems.get(kind).getActiveEffects().isEmpty()) {
                            problems.add(kind + ": applied a status effect: " + golems.get(kind).getActiveEffects());
                        }
                    }
                    TestSupport.done(helper, problems);
                });
    }

    private static void effect(List<String> problems, LivingEntity target, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
                               int amplifier, int ticks, String what) {
        MobEffectInstance inst = target.getEffect(effect);
        if (inst == null) {
            problems.add(what + ": effect missing");
        } else if (inst.getAmplifier() != amplifier || inst.getDuration() > ticks || inst.getDuration() < ticks - 20) {
            problems.add(what + ": amplifier " + inst.getAmplifier() + " duration " + inst.getDuration() + ", expected " + amplifier + "/" + ticks);
        }
    }

    @GameTest(template = "empty")
    public static void primal_arrows_damage_types(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ArmorStand stand = place(level, EntityType.ARMOR_STAND, helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        Map<PrimalType, DamageSource> sources = new EnumMap<>(PrimalType.class);
        for (PrimalType kind : PrimalType.values()) {
            PrimalArrow arrow = new PrimalArrow(level, stand, new ItemStack(TCItems.PRIMAL_ARROWS.get(kind).get()), null);
            sources.put(kind, arrow.damageSources().arrow(arrow, stand));
        }
        for (PrimalType kind : List.of(PrimalType.AER, PrimalType.ORDO)) {
            DamageSource s = sources.get(kind);
            if (!s.is(DamageTypeTags.BYPASSES_ARMOR) || !s.is(DamageTypeTags.IS_PROJECTILE)
                    || !s.is(TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("neoforge", "is_magic")))) {
                problems.add(kind + ": damage type should be a projectile, magic and bypass armour (" + s.type().msgId() + ")");
            }
        }
        DamageSource fire = sources.get(PrimalType.IGNIS);
        if (!fire.is(DamageTypeTags.IS_FIRE) || !fire.is(DamageTypeTags.IS_PROJECTILE) || fire.is(DamageTypeTags.BYPASSES_ARMOR)) {
            problems.add("ignis: damage type should be a fire projectile that does not bypass armour (" + fire.type().msgId() + ")");
        }
        for (PrimalType kind : List.of(PrimalType.AQUA, PrimalType.TERRA, PrimalType.PERDITIO)) {
            if (!sources.get(kind).is(net.minecraft.world.damagesource.DamageTypes.ARROW)) {
                problems.add(kind + ": should use the vanilla arrow damage type, got " + sources.get(kind).type().msgId());
            }
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(template = "empty")
    public static void primal_arrows_items_recipes_nbt(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        TagKey<Item> ours = TagKey.create(Registries.ITEM, ThaumicConcilium.id("primal_arrows"));
        ServerPlayer player = TestSupport.player(helper, "p5a");
        ArmorStand stand = place(level, EntityType.ARMOR_STAND, helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        int tested = 0;
        for (PrimalType kind : PrimalType.values()) {
            ItemStack stack = new ItemStack(TCItems.PRIMAL_ARROWS.get(kind).get());
            if (!stack.is(ItemTags.ARROWS)) {
                problems.add(kind + ": not in minecraft:arrows");
            }
            if (!stack.is(ours)) {
                problems.add(kind + ": not in thaumicconcilium:primal_arrows");
            }
            // recipe
            ResourceLocation id = ThaumicConcilium.id("arcane_workbench/primal_arrow_" + kind.id());
            RecipeHolder<?> holder = level.getRecipeManager().byKey(id).orElse(null);
            if (holder == null) {
                problems.add(kind + ": recipe " + id + " not loaded");
            } else {
                ItemStack out = holder.value().getResultItem(level.registryAccess());
                if (!out.is(stack.getItem()) || out.getCount() != 8) {
                    problems.add(kind + ": recipe gives " + out);
                }
                List<Ingredient> ing = holder.value().getIngredients();
                if (ing.size() != 9) {
                    problems.add(kind + ": recipe has " + ing.size() + " ingredients, expected 9");
                } else {
                    PrimalType other = PrimalType.byIndex(kind.ordinal() + 1);
                    if (!ing.get(4).test(crystal(level, kind.id())) || ing.get(4).test(crystal(level, other.id()))
                            || !ing.get(0).test(new ItemStack(Items.ARROW)) || ing.get(0).test(stack)) {
                        problems.add(kind + ": the recipe ingredients do not take an arrow around a " + kind.id() + " crystal");
                    }
                }
            }
            // entity: NBT keeps the type, the item decides the kind, shots fly 1.5x, pickup rules
            PrimalArrow arrow = new PrimalArrow(level, stand, stack.copy(), null);
            if (arrow.primalType() != kind) {
                problems.add(kind + ": arrow built from the item has type " + arrow.primalType());
            }
            CompoundTag tag = new CompoundTag();
            arrow.saveWithoutId(tag);
            PrimalArrow loaded = TCEntities.PRIMAL_ARROW.get().create(level);
            loaded.load(tag);
            if (loaded.primalType() != kind) {
                problems.add(kind + ": type after NBT round trip is " + loaded.primalType());
            }
            if (!loaded.getPickupItemStackOrigin().is(stack.getItem())) {
                problems.add(kind + ": pickup stack after NBT round trip is " + loaded.getPickupItemStackOrigin());
            }
            arrow.shoot(0.0, 0.0, 1.0, 1.0F, 0.0F);
            double speed = arrow.getDeltaMovement().length();
            if (Math.abs(speed - 1.5) > 0.01) {
                problems.add(kind + ": launch speed " + speed + " for velocity 1.0, expected 1.5");
            }
            if (arrow.pickup != AbstractArrow.Pickup.DISALLOWED) {
                problems.add(kind + ": a mob-shot arrow should not be pick-up-able");
            }
            PrimalArrow byPlayer = new PrimalArrow(level, player, stack.copy(), null);
            if (byPlayer.pickup != AbstractArrow.Pickup.ALLOWED || !byPlayer.getPickupItemStackOrigin().is(stack.getItem())) {
                problems.add(kind + ": a player-shot arrow should be pick-up-able and return " + kind.itemName());
            }
            tested++;
        }
        if (tested == 0) {
            problems.add("nothing tested");
        }
        org.slf4j.LoggerFactory.getLogger("packtest").info("Pack test: {} primal arrow kinds tested, {} problems", tested, problems.size());
        TestSupport.done(helper, problems);
    }
}
