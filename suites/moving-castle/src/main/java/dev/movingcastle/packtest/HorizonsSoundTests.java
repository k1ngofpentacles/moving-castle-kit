package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.leclowndu93150.thaumaturge.registry.TTWandParts;
import dev.movingcastle.thaumichorizons.golem.EntityPowderGolem;
import dev.movingcastle.thaumichorizons.planar.VortexAttenuatorBlock;
import dev.movingcastle.thaumichorizons.registry.THGolem;
import dev.movingcastle.thaumichorizons.registry.THItems;
import dev.movingcastle.thaumichorizons.registry.THPlanar;
import dev.movingcastle.thaumichorizons.registry.THTools;
import dev.movingcastle.thaumichorizons.tools.SyringeProjectile;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Horizons audio pass: the sounds the port plays on the server (cactus golem thorns, the attenuator's wand click, the syringe's arrow
 * hit). The portal ambient and the two screen clicks are client-only and have no GameTest.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSoundTests {
    private static final String BATCH = "horizons_sound";

    private HorizonsSoundTests() {
    }

    /** Records the ids of server sounds played inside the test's bounds until {@link #stop}. */
    private static final class Capture {
        final List<ResourceLocation> played = new ArrayList<>();
        final AABB box;
        final Consumer<PlayLevelSoundEvent.AtPosition> atPos;
        final Consumer<PlayLevelSoundEvent.AtEntity> atEntity;

        Capture(GameTestHelper helper) {
            this.box = helper.getBounds().inflate(3.0);
            this.atPos = e -> record(e.getSound() == null ? null : e.getSound().value(), e.getPosition());
            this.atEntity = e -> record(e.getSound() == null ? null : e.getSound().value(), e.getEntity().position());
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, this.atPos);
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtEntity.class, this.atEntity);
        }

        private void record(net.minecraft.sounds.SoundEvent sound, Vec3 at) {
            if (sound != null && this.box.contains(at)) {
                this.played.add(BuiltInRegistries.SOUND_EVENT.getKey(sound));
            }
        }

        void stop() {
            NeoForge.EVENT_BUS.unregister(this.atPos);
            NeoForge.EVENT_BUS.unregister(this.atEntity);
        }

        boolean has(String id) {
            return this.played.contains(ResourceLocation.parse(id));
        }
    }

    private static void finish(GameTestHelper helper, Capture capture, int delay, String expected, String what, java.util.function.BooleanSupplier extra) {
        helper.runAfterDelay(delay, () -> {
            capture.stop();
            if (!capture.has(expected)) {
                helper.fail(what + ": expected " + expected + ", heard " + capture.played);
            } else if (extra != null && !extra.getAsBoolean()) {
                helper.fail(what + ": sound played but the extra check failed");
            } else {
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void cactus_golem_thorns_plays_the_thorns_sound(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Capture capture = new Capture(helper);
        BlockPos gp = helper.absolutePos(new BlockPos(2, 2, 2));
        EntityPowderGolem golem = THGolem.POWDER_GOLEM.get().create(level);
        golem.moveTo(gp.getX() + 0.5, gp.getY(), gp.getZ() + 0.5, 0.0F, 0.0F);
        golem.setup(Blocks.CACTUS.defaultBlockState(), 1200, false, false, true, null);
        golem.setNoAi(true);
        level.addFreshEntity(golem);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(gp.getX() + 1.5, gp.getY(), gp.getZ() + 0.5, 0.0F, 0.0F);
        zombie.setNoAi(true);
        level.addFreshEntity(zombie);
        golem.hurt(golem.damageSources().mobAttack(zombie), 1.0F);
        finish(helper, capture, 5, "minecraft:enchant.thorns.hit", "cactus golem thorns", null);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void attenuator_wand_click_plays_the_host_tool_sound(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Capture capture = new Capture(helper);
        BlockPos rel = new BlockPos(2, 2, 2);
        BlockPos pos = helper.absolutePos(rel);
        level.setBlock(pos, THPlanar.VORTEX_ATTENUATOR.get().defaultBlockState().setValue(VortexAttenuatorBlock.FACING, Direction.NORTH), 3);
        net.neoforged.neoforge.common.util.FakePlayer player = new net.neoforged.neoforge.common.util.FakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("horizons-sound-wand".getBytes()), "h_sound_wand"));
        ItemStack wand = ItemWand.create(TTItems.WAND.get(), TTWandParts.CAP_IRON.get(), TTWandParts.ROD_WOOD.get(), false);
        WandVisHelper.fill(wand);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        helper.useBlock(rel, player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        finish(helper, capture, 3, "thaumaturge:tool", "attenuator wand click",
                () -> level.getBlockState(pos).getValue(VortexAttenuatorBlock.FACING) == Direction.UP);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void syringe_hit_plays_the_arrow_hit_sound(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Capture capture = new Capture(helper);
        BlockPos floor = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        SyringeProjectile syringe = new SyringeProjectile(level, floor.getX() + 0.5, floor.getY() + 4.0, floor.getZ() + 0.5,
                new ItemStack(THItems.INJECTION.get()));
        syringe.setDeltaMovement(0.0, -1.0, 0.0);
        level.addFreshEntity(syringe);
        helper.runAfterDelay(40, () -> {
            capture.stop();
            if (!capture.has("minecraft:entity.arrow.hit")) {
                helper.fail("syringe hit: expected minecraft:entity.arrow.hit, heard " + capture.played);
            } else {
                helper.succeed();
            }
        });
    }
}
