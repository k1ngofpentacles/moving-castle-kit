package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.Aspects;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.nodes.NodeModifier;
import com.leclowndu93150.thaumaturge.api.nodes.NodeType;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.cast.SpellTarget;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.aura.node.BlockEntityNode;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTDataComponents;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.registry.THTags;
import dev.movingcastle.thaumichorizons.registry.THTools;
import dev.movingcastle.thaumichorizons.tools.AlchemiteExplosions;
import dev.movingcastle.thaumichorizons.tools.AspectDrops;
import dev.movingcastle.thaumichorizons.tools.InjectorAmmo;
import dev.movingcastle.thaumichorizons.tools.InjectorItem;
import dev.movingcastle.thaumichorizons.tools.InjectorMenu;
import dev.movingcastle.thaumichorizons.tools.LightOrbBlock;
import dev.movingcastle.thaumichorizons.tools.PrimedAlchemite;
import dev.movingcastle.thaumichorizons.tools.SyringeProjectile;
import dev.movingcastle.thaumichorizons.tools.ThrownBlastPhial;
import dev.movingcastle.thaumichorizons.tools.focus.Disintegration;
import dev.movingcastle.thaumichorizons.tools.focus.Illumination;
import dev.movingcastle.thaumichorizons.tools.focus.Liquefaction;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Thaumic Horizons H5 cycle 1: Blast Phials, the Injector, Alchemite, and the Liquefaction / Disintegration / Illumination foci. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsToolsTests {
    private static final String BATCH = "horizons_h5_tools";
    /** The explosion test runs alone: its blast reaches the neighbouring arenas. */
    private static final String BLAST = "horizons_h5_alchemite";

    private HorizonsToolsTests() {
    }

    private static BlockPos spot(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(2, 1, 2));
    }

    private static ServerPlayer player(GameTestHelper helper, String prefix) {
        ServerPlayer player = TestSupport.player(helper, prefix);
        BlockPos at = spot(helper);
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
        return player;
    }

    private static Holder<IAspect> aspect(ServerLevel level, ResourceKey<IAspect> key) {
        return Aspects.resolve(level, key);
    }

    private static PotionContents speed(int ticks) {
        return new PotionContents(Optional.empty(), Optional.of(0xFF2222), List.of(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 1)));
    }

    private static ItemStack injection(int ticks) {
        ItemStack stack = new ItemStack(THItems.INJECTION.get());
        stack.set(DataComponents.POTION_CONTENTS, speed(ticks));
        return stack;
    }

    private static ItemStack phial(int ticks) {
        ItemStack stack = new ItemStack(THTools.BLAST_PHIAL.get());
        stack.set(DataComponents.POTION_CONTENTS, speed(ticks));
        return stack;
    }

    private static int ignis(ItemStack wand) {
        return WandVisHelper.getVis(wand, TTAspects.IGNIS);
    }

    /** A full wand in the player's first hotbar slot (the foci pay their per-block vis from hotbar wands). */
    private static ItemStack wandIn(ServerPlayer player) {
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(0, wand);
        return wand;
    }

    private static SpellTarget aimAt(BlockPos pos) {
        return SpellTarget.of(new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false), new Vec3(0, -1, 0));
    }

    private static List<ItemEntity> itemsNear(ServerLevel level, BlockPos pos, double r) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(r));
    }

    private static int crystals(List<ItemEntity> items, Holder<IAspect> aspect) {
        int n = 0;
        for (ItemEntity e : items) {
            AspectInstance a = e.getItem().get(TTDataComponents.CRYSTAL_ASPECT.get());
            if (e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get()) && a != null && a.aspect().equals(aspect)) {
                n += e.getItem().getCount();
            }
        }
        return n;
    }

    // ================================================================ blast phials
    /** The phial splashes everything within four blocks, the effect fading with distance; farther creatures are untouched. */
    @GameTest(template = "empty", batch = BATCH)
    public static void phial_splash_applies_effects_in_radius(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5p");
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
        Mob near = helper.spawnWithNoFreeWill(EntityType.COW, 3.5F, 1.0F, 2.5F);
        Mob mid = helper.spawnWithNoFreeWill(EntityType.COW, 2.5F, 1.0F, 5.5F);
        Mob far = helper.spawnWithNoFreeWill(EntityType.COW, 2.5F, 1.0F, 7.5F);
        ThrownBlastPhial thrown = new ThrownBlastPhial(level, player);
        thrown.setItem(phial(1000));
        thrown.setPos(at.x, at.y, at.z);
        level.addFreshEntity(thrown);
        thrown.burst();
        // original / vanilla falloff: factor 1 - distance / 4 (1 block: 0.75, 3 blocks: 0.25), duration scaled by it
        expect(problems, "cow 1 block away", near.getEffect(MobEffects.MOVEMENT_SPEED), 750);
        expect(problems, "cow 3 blocks away", mid.getEffect(MobEffects.MOVEMENT_SPEED), 250);
        if (far.hasEffect(MobEffects.MOVEMENT_SPEED)) {
            problems.add("a cow 5 blocks away was splashed");
        }
        if (!thrown.isRemoved()) {
            problems.add("the phial survived its impact");
        }
        TestSupport.done(helper, problems);
    }

    private static void expect(List<String> problems, String who, MobEffectInstance effect, int ticks) {
        if (effect == null) {
            problems.add(who + " has no effect");
        } else if (Math.abs(effect.getDuration() - ticks) > 3 || effect.getAmplifier() != 1) {
            problems.add(who + ": duration " + effect.getDuration() + " amplifier " + effect.getAmplifier() + ", expected about " + ticks + " amplifier 1");
        }
    }

    /** A hand throw consumes one phial and flies as a thrown phial; the Seroconverter's input tag lists the unfilled phial. */
    @GameTest(template = "empty", batch = BATCH)
    public static void phial_throws_and_registers(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5q");
        ItemStack stack = phial(600);
        stack.setCount(3);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.getItem().use(level, player, InteractionHand.MAIN_HAND);
        List<ThrownBlastPhial> flying = level.getEntitiesOfClass(ThrownBlastPhial.class, new AABB(player.blockPosition()).inflate(4));
        if (flying.size() != 1 || stack.getCount() != 2) {
            problems.add("expected one thrown phial and 2 left, found " + flying.size() + " and " + stack.getCount());
        } else if (flying.get(0).getItem().get(DataComponents.POTION_CONTENTS) == null) {
            problems.add("the thrown phial lost its potion contents");
        }
        flying.forEach(ThrownBlastPhial::discard);
        if (!new ItemStack(THTools.BLAST_PHIAL_BLOOD.get()).is(THTags.SEROCONVERTER_INPUT)) {
            problems.add("the unfilled blast phial is not a Seroconverter input");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ injector
    /** The original draw curve and its thresholds. */
    @GameTest(template = "empty", batch = BATCH)
    public static void injector_draw_curve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        if (Math.abs(InjectorItem.draw(30) - 1.0F) > 1e-5 || InjectorItem.draw(300) != 1.0F) {
            problems.add("a full draw is " + InjectorItem.draw(30));
        }
        float f10 = (float) ((1.0 / 9 + 2.0 / 3) / 3);
        if (Math.abs(InjectorItem.draw(10) - f10) > 1e-4) {
            problems.add("draw(10) = " + InjectorItem.draw(10) + ", expected " + f10);
        }
        if (InjectorItem.draw(2) >= 0.1F || InjectorItem.draw(5) < 0.1F) {
            problems.add("the 0.1 threshold is off: draw(2) " + InjectorItem.draw(2) + ", draw(5) " + InjectorItem.draw(5));
        }
        TestSupport.done(helper, problems);
    }

    /** Draw and release fires chamber 0 (syringe or phial), turns the drum, wears the injector, keeps its enchantments; a short pull does nothing. */
    @GameTest(template = "empty", batch = BATCH)
    public static void injector_loads_fires_and_rotates(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5i");
        ItemStack injector = new ItemStack(THTools.INJECTOR.get());
        Holder<Enchantment> power = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER);
        injector.enchant(power, 2);
        NonNullList<ItemStack> chambers = NonNullList.withSize(InjectorAmmo.SLOTS, ItemStack.EMPTY);
        chambers.set(0, injection(400));
        chambers.set(1, phial(400));
        InjectorAmmo.write(injector, chambers);
        player.getInventory().setItem(0, injector);
        InjectorItem item = (InjectorItem) injector.getItem();
        AABB around = new AABB(player.blockPosition()).inflate(6);

        item.releaseUsing(injector, level, player, item.getUseDuration(injector, player) - 2);   // 2 ticks: below the threshold
        if (!level.getEntitiesOfClass(SyringeProjectile.class, around).isEmpty() || !InjectorAmmo.read(injector).get(0).is(THItems.INJECTION.get())) {
            problems.add("a 2 tick pull fired or changed the drum");
        }
        item.releaseUsing(injector, level, player, item.getUseDuration(injector, player) - 30);  // a full draw
        List<SyringeProjectile> syringes = level.getEntitiesOfClass(SyringeProjectile.class, around);
        if (syringes.size() != 1) {
            problems.add("expected one syringe, found " + syringes.size());
        } else {
            SyringeProjectile s = syringes.get(0);
            if (!s.isCritArrow()) {
                problems.add("a full draw is not a critical shot");
            }
            if (s.getDeltaMovement().length() < 2.5) {
                problems.add("a full draw flies at only " + s.getDeltaMovement().length());
            }
            if (s.getItem().get(DataComponents.POTION_CONTENTS) == null) {
                problems.add("the syringe lost its injection");
            }
            if (s.getWeaponItem() == null || EnchantmentHelper.getItemEnchantmentLevel(power, s.getWeaponItem()) != 2) {
                problems.add("the syringe does not carry the injector's Power II");
            }
            s.discard();
        }
        NonNullList<ItemStack> after = InjectorAmmo.read(injector);
        if (!after.get(0).is(THTools.BLAST_PHIAL.get()) || !after.get(1).isEmpty()) {
            problems.add("the drum did not turn: chamber 0 is " + after.get(0) + ", chamber 1 " + after.get(1));
        }
        if (injector.getDamageValue() != 1) {
            problems.add("the injector took " + injector.getDamageValue() + " damage, expected 1");
        }
        if (EnchantmentHelper.getItemEnchantmentLevel(power, injector) != 2) {
            problems.add("firing lost the injector's enchantment");
        }
        item.releaseUsing(injector, level, player, item.getUseDuration(injector, player) - 20);
        if (level.getEntitiesOfClass(ThrownBlastPhial.class, around).size() != 1) {
            problems.add("the phial was not thrown from the second chamber");
        }
        level.getEntitiesOfClass(ThrownBlastPhial.class, around).forEach(ThrownBlastPhial::discard);
        // empty first chamber: a click turns the drum instead of drawing
        chambers = NonNullList.withSize(InjectorAmmo.SLOTS, ItemStack.EMPTY);
        chambers.set(3, injection(400));
        InjectorAmmo.write(injector, chambers);
        item.use(level, player, InteractionHand.MAIN_HAND);
        if (!InjectorAmmo.read(injector).get(2).is(THItems.INJECTION.get())) {
            problems.add("an empty chamber did not turn the drum: " + InjectorAmmo.read(injector));
        }
        TestSupport.done(helper, problems);
    }

    /** The drum's GUI keeps the enchantments (the original wiped the NBT), takes only injections and phials, and locks the held injector. */
    @GameTest(template = "empty", batch = BATCH)
    public static void injector_gui_keeps_enchantments(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5g");
        ItemStack injector = new ItemStack(THTools.INJECTOR.get());
        Holder<Enchantment> power = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER);
        injector.enchant(power, 3);
        injector.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Old Reliable"));
        player.getInventory().setItem(0, injector);
        InjectorMenu menu = new InjectorMenu(1, player.getInventory(), InteractionHand.MAIN_HAND);
        menu.drum().setItem(2, injection(300));
        menu.drum().setItem(5, phial(300));
        if (menu.getSlot(2).mayPlace(new ItemStack(Items.STONE)) || !menu.getSlot(2).mayPlace(injection(10)) || !menu.getSlot(2).mayPlace(phial(10))) {
            problems.add("the chamber slots accept the wrong items");
        }
        int lockedSlot = InjectorAmmo.SLOTS + 27;   // the held hotbar slot 0
        menu.clicked(lockedSlot, 0, ClickType.PICKUP, player);
        if (!menu.getCarried().isEmpty() || player.getInventory().getItem(0) != injector) {
            problems.add("the held injector's slot could be clicked");
        }
        menu.removed(player);
        if (EnchantmentHelper.getItemEnchantmentLevel(power, injector) != 3) {
            problems.add("closing the GUI lost the enchantment (original bug)");
        }
        if (!"Old Reliable".equals(injector.getHoverName().getString())) {
            problems.add("closing the GUI lost the custom name");
        }
        NonNullList<ItemStack> read = InjectorAmmo.read(injector);
        if (!read.get(2).is(THItems.INJECTION.get()) || !read.get(5).is(THTools.BLAST_PHIAL.get()) || !read.get(0).isEmpty()) {
            problems.add("the chambers were not saved in place: " + read);
        }
        // reopen: the same contents come back
        InjectorMenu again = new InjectorMenu(2, player.getInventory(), InteractionHand.MAIN_HAND);
        if (!again.drum().getItem(2).is(THItems.INJECTION.get()) || !again.drum().getItem(5).is(THTools.BLAST_PHIAL.get())) {
            problems.add("a reopened drum lost its contents");
        }
        TestSupport.done(helper, problems);
    }

    /** A syringe that hits injects its target and is used up; one that misses sticks in the ground and can be picked up again. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void syringe_hits_and_recovery(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5s");
        player.moveTo(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)).x, helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)).y, helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)).z);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 4.5F, 1.0F, 2.5F);
        helper.runAfterDelay(10, () -> {
        Vec3 from = new Vec3(cow.getX() - 3.0, cow.getY() + 0.7, cow.getZ());
        SyringeProjectile hit = new SyringeProjectile(level, from.x, from.y, from.z, injection(500));
        hit.shoot(1.0, 0.0, 0.0, 1.5F, 0.0F);
        level.addFreshEntity(hit);
        BlockPos wall = helper.absolutePos(new BlockPos(2, 1, 5));
        level.setBlock(wall.east(3), Blocks.STONE.defaultBlockState(), 3);
        Vec3 from2 = new Vec3(cow.getX() - 3.0, cow.getY() + 1.0, cow.getZ() + 2.0);
        SyringeProjectile miss = new SyringeProjectile(level, from2.x, from2.y, from2.z, injection(500));
        miss.shoot(0.0, -1.0, 0.0, 1.5F, 0.0F);
        level.addFreshEntity(miss);
        helper.runAfterDelay(30, () -> {
            List<String> problems = new ArrayList<>();
            if (!cow.hasEffect(MobEffects.MOVEMENT_SPEED)) {
                problems.add("the cow was not injected: syringe at " + hit.position() + " removed " + hit.isRemoved() + " motion " + hit.getDeltaMovement() + " cow at " + cow.position() + " hp " + cow.getHealth() + "; miss removed " + miss.isRemoved() + " " + miss.getRemovalReason() + " at " + miss.position());
            }
            if (!hit.isRemoved()) {
                problems.add("the syringe that hit is still there");
            }
            if (miss.isRemoved()) {
                problems.add("the syringe that missed is gone");
            } else {
                miss.playerTouch(player);
                int found = 0;
                for (ItemStack s : player.getInventory().items) {
                    if (s.is(THItems.INJECTION.get()) && s.get(DataComponents.POTION_CONTENTS) != null) {
                        found++;
                    }
                }
                if (found != 1 || !miss.isRemoved()) {
                    problems.add("the missed syringe was not picked up with its injection (found " + found + ")");
                }
            }
            TestSupport.done(helper, problems);
        });
        });
    }

    // ================================================================ alchemite
    /** Lighting, the primed entity, the blast: blocks with aspects give crystals instead of drops, creatures die, a neighbour chains. */
    @GameTest(template = "big", batch = BLAST, timeoutTicks = 260)
    public static void alchemite_ignites_blasts_and_chains(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5a");
        BlockPos a = spot(helper);
        BlockPos iron = a.east(2);
        BlockPos stone = a.south(2);
        BlockPos second = a.north(2);
        level.setBlock(a, THTools.ALCHEMITE.get().defaultBlockState(), 3);
        level.setBlock(iron, Blocks.IRON_BLOCK.defaultBlockState(), 3);
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(second, THTools.ALCHEMITE.get().defaultBlockState(), 3);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 3.5F, 1.0F, 3.5F);
        BlockState alchemite = THTools.ALCHEMITE.get().defaultBlockState();
        AspectList ironAspects = AspectDrops.aspectsOf(Blocks.IRON_BLOCK.defaultBlockState());
        AspectList stoneAspects = AspectDrops.aspectsOf(Blocks.STONE.defaultBlockState());
        AspectList alchAspects = AspectDrops.aspectsOf(alchemite);
        List<String> early = new ArrayList<>();
        if (ironAspects.isEmpty() || alchAspects.isEmpty()) {
            early.add("the aspect index has nothing for iron blocks or alchemite (iron " + ironAspects + ", alchemite " + alchAspects + ")");
        }
        // light it the TNT way
        ((net.minecraft.world.level.block.TntBlock) alchemite.getBlock()).onCaughtFire(alchemite, level, a, null, player);
        level.removeBlock(a, false);
        List<PrimedAlchemite> lit = level.getEntitiesOfClass(PrimedAlchemite.class, new AABB(a).inflate(2));
        if (lit.size() != 1 || lit.get(0).getFuse() != 80 || lit.get(0).getOwner() != player || !lit.get(0).getBlockState().is(THTools.ALCHEMITE.get())) {
            early.add("lighting gave " + lit.size() + " primed alchemite" + (lit.isEmpty() ? "" : " with fuse " + lit.get(0).getFuse()));
        }
        if (!early.isEmpty()) {
            TestSupport.done(helper, early);
            return;
        }
        lit.get(0).setFuse(2);
        helper.runAfterDelay(8, () -> {
            List<String> problems = new ArrayList<>();
            if (!level.getBlockState(iron).isAir() || !level.getBlockState(stone).isAir()) {
                problems.add("the iron or stone block survived the blast");
            }
            List<ItemEntity> items = itemsNear(level, a, 9);
            for (ItemEntity e : items) {
                if (e.getItem().is(Items.IRON_INGOT) || e.getItem().is(Items.IRON_BLOCK) || e.getItem().is(Items.COBBLESTONE)) {
                    problems.add("a normal drop came out of a converted block: " + e.getItem());
                }
            }
            for (AspectInstance want : ironAspects.entries()) {
                int expected = want.amount() + stoneAspects.amountOf(want.aspect()) + alchAspects.amountOf(want.aspect());
                int got = crystals(items, want.aspect());
                if (got < expected) {
                    problems.add("iron aspect " + want.aspect().getKey().location() + ": " + got + " crystals, expected at least " + expected);
                }
            }
            if (items.stream().noneMatch(e -> e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get()) && e.isInvulnerable())) {
                problems.add("no invulnerable crystal entity");
            }
            if (cow.isAlive()) {
                problems.add("the cow standing in the blast lives (health " + cow.getHealth() + ")");
            }
            List<PrimedAlchemite> chained = level.getEntitiesOfClass(PrimedAlchemite.class, new AABB(a).inflate(6));
            if (chained.size() != 1 || chained.get(0).getFuse() > 29) {
                problems.add("expected one chained alchemite with a fuse of at most 29, found " + chained.size()
                        + (chained.isEmpty() ? "" : " with fuse " + chained.get(0).getFuse()));
            }
            if (!problems.isEmpty()) {
                TestSupport.done(helper, problems);
                return;
            }
            helper.runAfterDelay(40, () -> {
                List<String> late = new ArrayList<>();
                if (!level.getEntitiesOfClass(PrimedAlchemite.class, new AABB(a).inflate(12)).isEmpty()) {
                    late.add("the chained alchemite never went off");
                }
                TestSupport.done(helper, late);
            });
        });
    }

    /** The node outcomes of the blast: destroyed with its aspects as crystals, fading, or unstable. */
    @GameTest(template = "empty", batch = BATCH)
    public static void alchemite_node_outcomes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        Holder<IAspect> aer = aspect(level, TTAspects.AER);
        Holder<IAspect> ignis = aspect(level, TTAspects.IGNIS);
        BlockPos[] spots = {spot(helper), spot(helper).east(3), spot(helper).south(3)};
        float[] rolls = {0.1F, 0.3F, 0.8F};
        for (int i = 0; i < 3; i++) {
            level.setBlock(spots[i], TTBlocks.NODE.get().defaultBlockState(), 3);
            if (!(level.getBlockEntity(spots[i]) instanceof BlockEntityNode node)) {
                problems.add("no node block entity at " + spots[i]);
                continue;
            }
            node.setAspects(AspectList.of(new AspectInstance(aer, 3), new AspectInstance(ignis, 2)));
            node.setNodeModifier(NodeModifier.BRIGHT);
            AlchemiteExplosions.node(level, spots[i], Vec3.atCenterOf(spots[i]), rolls[i]);
        }
        List<ItemEntity> items = itemsNear(level, spot(helper), 6);
        if (!level.getBlockState(spots[0]).isAir() || crystals(items, aer) != 3 || crystals(items, ignis) != 2) {
            problems.add("roll 0.1: node " + level.getBlockState(spots[0]) + ", crystals aer " + crystals(items, aer) + " ignis " + crystals(items, ignis));
        }
        if (level.getBlockEntity(spots[1]) instanceof BlockEntityNode n && n.getNodeModifier() != NodeModifier.FADING) {
            problems.add("roll 0.3: modifier " + n.getNodeModifier() + ", expected FADING");
        }
        if (level.getBlockEntity(spots[2]) instanceof BlockEntityNode n && (n.getNodeType() != NodeType.UNSTABLE || n.getNodeModifier() != null)) {
            problems.add("roll 0.8: type " + n.getNodeType() + " modifier " + n.getNodeModifier() + ", expected UNSTABLE and none");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Liquefaction
    private static boolean pulses(ServerPlayer player, ServerLevel level, BlockPos pos, Liquefaction.Settings s, int[] ticksOut) {
        long now = 10_000L;
        for (int i = 0; i < 80; i++) {
            Liquefaction.Result r = Liquefaction.pulse(player, level, aimAt(pos), s, now);
            now += 5;
            if (r == Liquefaction.Result.DONE) {
                ticksOut[0] = i * 5;
                return true;
            }
            if (r == Liquefaction.Result.NOTHING || r == Liquefaction.Result.NO_VIS) {
                return false;
            }
        }
        return false;
    }

    /** Stone takes about 133 ticks to melt into a lava source; ice, grass, leaves and cobweb go at once; each block costs 0.40 ignis. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void liquefaction_block_classes(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5l");
        ItemStack wand = wandIn(player);
        BlockPos p = spot(helper).east(1);
        Liquefaction.Settings plain = new Liquefaction.Settings(0, 0, false, false);
        int[] ticks = {0};
        int before = ignis(wand);
        level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
        if (!pulses(player, level, p, plain, ticks) || !level.getFluidState(p).isSource() || !level.getFluidState(p).is(Fluids.LAVA)) {
            problems.add("stone did not become a lava source: " + level.getBlockState(p));
        } else if (ticks[0] < 100 || ticks[0] > 170) {
            problems.add("stone took " + ticks[0] + " ticks, the original needs about 133");
        }
        int spent = before - ignis(wand);
        if (spent < 30 || spent > 70) {
            problems.add("one block cost " + spent + " centivis of ignis, expected about 40");
        }
        Object[][] cases = {{Blocks.ICE, Blocks.WATER}, {Blocks.GRASS_BLOCK, Blocks.DIRT}, {Blocks.OAK_LEAVES, Blocks.AIR}, {Blocks.COBWEB, Blocks.AIR},
                {Blocks.SAND, Blocks.GLASS}, {Blocks.COBBLESTONE, Blocks.STONE}};
        for (Object[] c : cases) {
            level.setBlock(p, ((Block) c[0]).defaultBlockState(), 3);
            if (!pulses(player, level, p, plain, ticks) || !level.getBlockState(p).is((Block) c[1])) {
                problems.add(((Block) c[0]).getName().getString() + " became " + level.getBlockState(p) + ", expected " + ((Block) c[1]).getName().getString());
            }
        }
        // unmeltable (bedrock) and unclassified (a diamond block) blocks are left alone and cost nothing
        for (Block b : new Block[]{Blocks.BEDROCK, Blocks.DIAMOND_BLOCK}) {
            level.setBlock(p, b.defaultBlockState(), 3);
            int v = ignis(wand);
            if (Liquefaction.pulse(player, level, aimAt(p), plain, 20_000) != Liquefaction.Result.NOTHING || !level.getBlockState(p).is(b) || ignis(wand) != v) {
                problems.add(b.getName().getString() + " was touched or charged");
            }
        }
        // wood: charcoal (smelted result is not a block: an item drops), then flammable planks catch fire... a log has a recipe
        level.setBlock(p, Blocks.OAK_LOG.defaultBlockState(), 3);
        pulses(player, level, p, plain, ticks);
        if (!level.getBlockState(p).isAir() || itemsNear(level, p, 2).stream().noneMatch(e -> e.getItem().is(Items.CHARCOAL))) {
            problems.add("an oak log was not smelted to charcoal: " + level.getBlockState(p));
        }
        TestSupport.done(helper, problems);
    }

    /** Ores: a plain smelt gives one ingot; purity doubles it through the cluster; nuggets add the infernal furnace's bonus; no vis changes nothing. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void liquefaction_ores_purity_and_nuggets(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5o");
        ItemStack wand = wandIn(player);
        BlockPos p = spot(helper).east(1);
        int[] ticks = {0};
        level.setBlock(p, Blocks.IRON_ORE.defaultBlockState(), 3);
        pulses(player, level, p, new Liquefaction.Settings(0, 0, false, false), ticks);
        int plain = itemsNear(level, p, 2).stream().filter(e -> e.getItem().is(Items.IRON_INGOT)).mapToInt(e -> e.getItem().getCount()).sum();
        itemsNear(level, p, 2).forEach(ItemEntity::discard);
        level.setBlock(p, Blocks.IRON_ORE.defaultBlockState(), 3);
        pulses(player, level, p, new Liquefaction.Settings(0, 0, true, false), ticks);
        int pure = itemsNear(level, p, 2).stream().filter(e -> e.getItem().is(Items.IRON_INGOT)).mapToInt(e -> e.getItem().getCount()).sum();
        itemsNear(level, p, 2).forEach(ItemEntity::discard);
        if (plain != 1 || pure <= plain) {
            problems.add("iron ore gave " + plain + " ingots plain and " + pure + " with purity (expected 1 and more)");
        }
        if (Liquefaction.nuggetItem(Blocks.IRON_ORE.defaultBlockState()).isEmpty()) {
            problems.add("the infernal bonus table has no nugget for iron ore");
        } else {
            int nuggets = 0;
            for (int i = 0; i < 40; i++) {
                level.setBlock(p, Blocks.IRON_ORE.defaultBlockState(), 3);
                Liquefaction.process(player, level, p, new Liquefaction.Settings(0, 3, false, false));
            }
            nuggets = itemsNear(level, p, 3).stream().filter(e -> e.getItem().is(Items.IRON_NUGGET)).mapToInt(e -> e.getItem().getCount()).sum();
            if (nuggets <= 0 || nuggets > 120) {
                problems.add("40 ores with nuggets III gave " + nuggets + " nuggets (expected about 54)");
            }
        }
        itemsNear(level, p, 3).forEach(ItemEntity::discard);
        // an empty wand: nothing happens and the block stays
        player.getInventory().setItem(0, ItemStack.EMPTY);
        level.setBlock(p, Blocks.IRON_ORE.defaultBlockState(), 3);
        if (Liquefaction.process(player, level, p, new Liquefaction.Settings(0, 0, false, false)) || !level.getBlockState(p).is(Blocks.IRON_ORE)) {
            problems.add("a block was smelted without vis");
        }
        TestSupport.done(helper, problems);
    }

    /** Items on the ground smelt whole (one payment per stack), creatures burn for 1.0 (no ignition), the 3x3x3 setting pays per block, protection refuses. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void liquefaction_items_creatures_area_and_protection(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5m");
        ItemStack wand = wandIn(player);
        BlockPos p = spot(helper).east(1);
        Liquefaction.Settings plain = new Liquefaction.Settings(0, 0, false, false);
        ItemEntity sand = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, new ItemStack(Items.SAND, 8));
        sand.setNoGravity(true);
        sand.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(sand);
        int v = ignis(wand);
        Liquefaction.Result r = Liquefaction.pulse(player, level, aimAt(p), plain, 100);
        if (r != Liquefaction.Result.PROGRESS || !sand.getItem().is(Items.GLASS) || sand.getItem().getCount() != 8) {
            problems.add("8 sand became " + sand.getItem() + " (" + r + ")");
        }
        int spent = v - ignis(wand);
        if (spent < 30 || spent > 70) {
            problems.add("smelting a stack cost " + spent + ", expected one payment of about 40");
        }
        sand.discard();
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 4.5F, 1.0F, 2.5F);
        float health = cow.getHealth();
        Liquefaction.pulse(player, level, SpellTarget.entity(cow, new Vec3(1, 0, 0)), new Liquefaction.Settings(2, 0, false, false), 200);
        if (Math.abs((health - cow.getHealth()) - 2.0F) > 0.01F || cow.getRemainingFireTicks() > 0) {
            problems.add("one pulse at potency 2 took " + (health - cow.getHealth()) + " health (expected 2.0, no ignition) and left " + cow.getRemainingFireTicks() + " fire ticks");
        }
        // 3 x 3 x 3 of leaves in a single pulse, paid per block
        BlockPos c = spot(helper).south(1).above(1);
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            level.setBlock(q, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        }
        int before = ignis(wand);
        Liquefaction.Result big = Liquefaction.pulse(player, level, aimAt(c), new Liquefaction.Settings(0, 0, false, true), 300);
        for (long t = 305; big == Liquefaction.Result.PROGRESS && t < 400; t += 5) {
            big = Liquefaction.pulse(player, level, aimAt(c), new Liquefaction.Settings(0, 0, false, true), t);
        }
        long left = BlockPos.betweenClosedStream(c.offset(-1, -1, -1), c.offset(1, 1, 1)).filter(q -> level.getBlockState(q).is(Blocks.OAK_LEAVES)).count();
        int cost = before - ignis(wand);
        if (left != 0 || cost < 27 * 30 || cost > 27 * 60) {
            problems.add("the 3x3x3 pulse left " + left + " leaves and cost " + cost + " centivis (expected 0 and about 1080)");
        }
        // protection: a cancelled break event stops it and costs nothing
        Consumer<BlockEvent.BreakEvent> deny = e -> e.setCanceled(true);
        NeoForge.EVENT_BUS.addListener(deny);
        level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        int v2 = ignis(wand);
        boolean changed = Liquefaction.process(player, level, p, plain);
        NeoForge.EVENT_BUS.unregister(deny);
        if (changed || !level.getBlockState(p).is(Blocks.OAK_LEAVES) || ignis(wand) != v2) {
            problems.add("a protected block was changed or charged");
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ Disintegration
    /** Blocks with aspects become crystals and no other drop; hardness sets the time; each block costs 0.30 of three primals. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void disintegration_blocks_items_and_creatures(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5d");
        ItemStack wand = wandIn(player);
        BlockPos p = spot(helper).east(1);
        Disintegration.Settings plain = new Disintegration.Settings(0, 0, false);
        AspectList aspects = AspectDrops.aspectsOf(Blocks.IRON_BLOCK.defaultBlockState());
        if (aspects.isEmpty()) {
            problems.add("the aspect index has nothing for an iron block");
        }
        level.setBlock(p, Blocks.IRON_BLOCK.defaultBlockState(), 3);
        int ign = ignis(wand), per = WandVisHelper.getVis(wand, TTAspects.PERDITIO), ter = WandVisHelper.getVis(wand, TTAspects.TERRA);
        long now = 1000;
        int pulses = 0;
        Disintegration.Result r = Disintegration.Result.PROGRESS;
        while (r == Disintegration.Result.PROGRESS && pulses < 80) {
            r = Disintegration.pulse(player, level, aimAt(p), plain, now);
            now += 5;
            pulses++;
        }
        // iron block hardness 5.0 at 0.05 a tick: 100 ticks
        if (r != Disintegration.Result.DONE || !level.getBlockState(p).isAir() || pulses * 5 < 80 || pulses * 5 > 130) {
            problems.add("the iron block: " + r + " after " + pulses * 5 + " ticks, block " + level.getBlockState(p));
        }
        List<ItemEntity> items = itemsNear(level, p, 3);
        for (AspectInstance a : aspects.entries()) {
            if (crystals(items, a.aspect()) != a.amount()) {
                problems.add("aspect " + a.aspect().getKey().location() + ": " + crystals(items, a.aspect()) + " crystals, expected " + a.amount());
            }
        }
        if (items.stream().anyMatch(e -> !e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get()))) {
            problems.add("a non-crystal item dropped: " + items);
        }
        for (int[] d : new int[][]{{ign - ignis(wand), 30}, {per - WandVisHelper.getVis(wand, TTAspects.PERDITIO), 30}, {ter - WandVisHelper.getVis(wand, TTAspects.TERRA), 30}}) {
            if (d[0] < 25 || d[0] > 60) {
                problems.add("a block cost " + d[0] + " centivis of a primal, expected about 30");
            }
        }
        items.forEach(ItemEntity::discard);
        // loose items: crystals per aspect x stack size; a crystal is left alone; players are immune; creatures take dissolve damage
        ItemEntity ingots = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, new ItemStack(Items.IRON_INGOT, 3));
        ingots.setNoGravity(true);
        ingots.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(ingots);
        AspectList ingotAspects = com.leclowndu93150.thaumaturge.api.aspect.AspectIndexAccess.of(new ItemStack(Items.IRON_INGOT));
        Disintegration.pulse(player, level, aimAt(p), plain, 5000);
        if (!ingots.isRemoved() || ingotAspects.isEmpty()) {
            problems.add("the ingot stack was not unmade");
        } else {
            List<ItemEntity> out = itemsNear(level, p, 3);
            for (AspectInstance a : ingotAspects.entries()) {
                if (crystals(out, a.aspect()) != a.amount() * 3) {
                    problems.add("ingots: aspect " + a.aspect().getKey().location() + " gave " + crystals(out, a.aspect()) + ", expected " + a.amount() * 3);
                }
            }
            out.forEach(ItemEntity::discard);
        }
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 4.5F, 1.0F, 2.5F);
        float health = cow.getHealth();
        Disintegration.pulse(player, level, SpellTarget.entity(cow, new Vec3(1, 0, 0)), new Disintegration.Settings(2, 2, false), 6000);
        if (Math.abs((health - cow.getHealth()) - 2.0F) > 0.01F) {
            problems.add("potency 2 enervation 2 did " + (health - cow.getHealth()) + " damage, expected 2.0");
        }
        if (!cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            problems.add("enervation did not slow the cow");
        }
        ServerPlayer other = TestSupport.player(helper, "h5e");
        Disintegration.Result immune = Disintegration.pulse(player, level, SpellTarget.entity(other, new Vec3(1, 0, 0)), plain, 7000);
        if (immune != Disintegration.Result.NOTHING || other.getHealth() < other.getMaxHealth()) {
            problems.add("a player was hurt by the beam (" + immune + ")");
        }
        // without vis the ingots stay
        player.getInventory().setItem(0, ItemStack.EMPTY);
        ItemEntity again = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, new ItemStack(Items.IRON_INGOT, 2));
        again.setNoGravity(true);
        again.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(again);
        Disintegration.Result none = Disintegration.pulse(player, level, aimAt(p), plain, 8000);
        if (none != Disintegration.Result.NO_VIS || again.isRemoved()) {
            problems.add("an unpaid item stack was removed (original bug) or the result is " + none);
        }
        again.discard();
        TestSupport.done(helper, problems);
    }

    // ================================================================ Illumination
    /** An orb in the empty cell beside the face, light 14, the dye colour, 1 aer + 1 ignis; the solar orb burns undead only. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void illumination_places_orbs(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, "h5n");
        ItemStack wand = wandIn(player);
        BlockPos base = spot(helper).east(2).below();
        level.setBlock(base, Blocks.STONE.defaultBlockState(), 3);
        BlockPos cell = base.above();
        level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
        int aer = WandVisHelper.getVis(wand, TTAspects.AER), ign = ignis(wand);
        Illumination.Result r = Illumination.place(player, level, base, Direction.UP, 5, false);
        BlockState orb = level.getBlockState(cell);
        if (r != Illumination.Result.PLACED || !orb.is(THTools.LIGHT_ORB.get()) || orb.getValue(LightOrbBlock.COLOUR) != 5) {
            problems.add("no purple orb: " + r + " " + orb);
        }
        if (orb.getLightEmission() != 14 || orb.getDestroySpeed(level, cell) != 0.0F || !orb.getCollisionShape(level, cell).isEmpty()) {
            problems.add("the orb is not a light-14, instantly breakable, non-solid block");
        }
        int spentAer = aer - WandVisHelper.getVis(wand, TTAspects.AER), spentIgnis = ign - ignis(wand);
        if (spentAer < 90 || spentAer > 140 || spentIgnis < 90 || spentIgnis > 140) {
            problems.add("an orb cost aer " + spentAer + " and ignis " + spentIgnis + " centivis, expected about 100 each");
        }
        if (Illumination.place(player, level, base, Direction.UP, 5, false) != Illumination.Result.OCCUPIED) {
            problems.add("a second orb went into an occupied cell");
        }
        BlockPos side = base.east();
        level.setBlock(side, Blocks.STONE.defaultBlockState(), 3);
        if (Illumination.place(player, level, side, Direction.UP, 3, true) != Illumination.Result.PLACED || !level.getBlockState(side.above()).is(THTools.LIGHT_ORB_SOLAR.get())) {
            problems.add("the solar orb was not placed");
        }
        // solar: undead burn, others do not; plain orb: nobody burns
        Mob zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1.5F, 1.0F, 4.5F);
        zombie.setRemainingFireTicks(0);
        BlockState solar = level.getBlockState(side.above());
        solar.entityInside(level, side.above(), zombie);
        if (zombie.getRemainingFireTicks() < 100) {
            problems.add("the solar orb did not light a zombie (" + zombie.getRemainingFireTicks() + ")");
        }
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 3.5F, 1.0F, 4.5F);
        solar.entityInside(level, side.above(), cow);
        if (cow.getRemainingFireTicks() > 0) {
            problems.add("a solar orb burned a cow");
        }
        Mob zombie2 = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 0.5F, 1.0F, 4.5F);
        zombie2.setRemainingFireTicks(0);
        orb.entityInside(level, cell, zombie2);
        if (zombie2.getRemainingFireTicks() > 0) {
            problems.add("a plain orb burned a zombie");
        }
        // an empty wand places nothing
        player.getInventory().setItem(0, ItemStack.EMPTY);
        level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
        BlockPos other = base;
        if (Illumination.place(player, level, other, Direction.UP, 1, false) != Illumination.Result.NO_VIS || !level.getBlockState(other.above()).isAir()) {
            problems.add("an orb was placed without vis: " + level.getBlockState(other.above()));
        }
        TestSupport.done(helper, problems);
    }

    // ================================================================ the spell parts through real casts
    private static ItemStack focus(Spell spell) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_1.get());
        Spells.setSpell(focus, spell);
        return focus;
    }

    private static SpellNode node(String ns, String part, Map<String, Integer> settings, List<SpellNode> children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(settings), children);
    }

    private static String why(ServerLevel level, ServerPlayer player, ItemStack focus) {
        var summary = Spells.analyze(Spells.spellOf(focus), Spells.tierOf(focus).orElse(null), level.registryAccess(), player);
        StringBuilder sb = new StringBuilder("[valid " + summary.valid() + " vis " + summary.vis() + " interval " + summary.pulseInterval());
        summary.problems().forEach(p -> sb.append(" ").append(p.message().getString()));
        return sb.append("]").toString();
    }

    private static Spell tree(CastStyle style, SpellNode first) {
        return new Spell(style, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of(first)));
    }

    /** The three parts load, and real casts do the work: Illumination on a Touch, Liquefaction and Disintegration on a Beam. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void the_parts_work_through_real_casts(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        for (String part : new String[]{"liquefaction", "disintegration", "illumination"}) {
            if (Spells.part(level.registryAccess(), ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumichorizons", part))).isEmpty()) {
                problems.add("spell part " + part + " is not loaded");
            }
        }
        if (!problems.isEmpty()) {
            TestSupport.done(helper, problems);
            return;
        }
        ServerPlayer player = player(helper, "h5c");
        TestSupport.grantResearch(player);
        BlockPos below = spot(helper).below();
        // Illumination: look straight down at the block below, touch
        level.setBlock(below, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(spot(helper), Blocks.AIR.defaultBlockState(), 3);
        player.moveTo(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5, 0.0F, 90.0F);
        ItemStack wand = TestSupport.fullWand();
        player.getInventory().setItem(0, wand);
        ItemStack focus = focus(tree(CastStyle.INSTANT, node("thaumaturge", "touch", Map.of(),
                List.of(node("thaumichorizons", "illumination", Map.of("colour", 9, "solar", 1), List.of())))));
        ((ItemWand) wand.getItem()).socketFocus(wand, focus);
        SpellCasting.use(level, player, InteractionHand.MAIN_HAND, wand, focus);
        BlockState orb = level.getBlockState(spot(helper));
        if (!orb.is(THTools.LIGHT_ORB_SOLAR.get()) || orb.getValue(LightOrbBlock.COLOUR) != 9) {
            problems.add("a cast of Illumination left " + orb + " (expected a pink solar orb)");
        }
        // Liquefaction on a Beam: stone below turns to lava
        BlockPos stone = spot(helper).above();
        level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
        player.moveTo(spot(helper).west(2).getX() + 0.5, spot(helper).getY(), spot(helper).getZ() + 0.5, -90.0F, 0.0F);
        ItemStack beam = focus(tree(CastStyle.CHANNELED, node("thaumaturge", "beam", Map.of("range", 12),
                List.of(node("thaumichorizons", "liquefaction", Map.of(), List.of())))));
        ((ItemWand) wand.getItem()).socketFocus(wand, beam);
        player.setData(com.leclowndu93150.thaumaturge.registry.TTAttachments.CASTER_COOLDOWN, 0L);
        for (int t = 1; t <= 4000 && !level.getFluidState(stone).is(Fluids.LAVA); t++) {
            SpellCasting.tick(level, player, wand, beam, t);
        }
        if (!level.getFluidState(stone).is(Fluids.LAVA)) {
            problems.add("a channelled Liquefaction did not melt the stone at " + stone + ": " + level.getBlockState(stone) + " vis " + WandVisHelper.getVis(wand, TTAspects.IGNIS) + "/" + WandVisHelper.getVis(wand, TTAspects.AER) + "/" + WandVisHelper.getVis(wand, TTAspects.PERDITIO) + " " + why(level, player, beam));
        }
        // Disintegration on a Beam: an iron block below becomes crystals
        WandVisHelper.fill(wand);
        for (int dx = 0; dx <= 2; dx++) { level.setBlock(spot(helper).above().west(dx), Blocks.AIR.defaultBlockState(), 3); level.setBlock(spot(helper).above().west(dx).below(), Blocks.AIR.defaultBlockState(), 3); }
        BlockPos iron = spot(helper).above().west(2);
        level.setBlock(iron, Blocks.IRON_BLOCK.defaultBlockState(), 3);
        player.moveTo(spot(helper).west(1).getX() + 0.5, spot(helper).getY(), spot(helper).getZ() + 0.5, 90.0F, 0.0F);
        ItemStack unmake = focus(tree(CastStyle.CHANNELED, node("thaumaturge", "beam", Map.of("range", 12),
                List.of(node("thaumichorizons", "disintegration", Map.of(), List.of())))));
        ((ItemWand) wand.getItem()).socketFocus(wand, unmake);
        player.setData(com.leclowndu93150.thaumaturge.registry.TTAttachments.CASTER_COOLDOWN, 0L);
        for (int t = 1; t <= 4000 && !level.getBlockState(iron).isAir(); t++) {
            SpellCasting.tick(level, player, wand, unmake, t);
        }
        if (!level.getBlockState(iron).isAir() || itemsNear(level, iron, 3).stream().noneMatch(e -> e.getItem().is(TTItems.ESSENTIA_CRYSTAL.get()))) {
            problems.add("a channelled Disintegration did not unmake the iron block: " + level.getBlockState(iron) + " " + why(level, player, unmake));
        }
        TestSupport.done(helper, problems);
    }
}
