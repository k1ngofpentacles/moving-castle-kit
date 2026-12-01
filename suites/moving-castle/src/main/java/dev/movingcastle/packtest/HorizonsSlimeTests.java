package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.registry.TTSounds;
import dev.movingcastle.thaumichorizons.planar.entity.MedSlime;
import dev.movingcastle.thaumichorizons.planar.entity.VoltSlime;
import dev.movingcastle.thaumichorizons.registry.THPlanarBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** H8 step 1 part 2: the Volt Slime (thunder on its attacker) and the Med Slime (heals a hurt player it touches), spawn egg only. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class HorizonsSlimeTests {
    private static final String BATCH = "horizons_h8_slimes";

    private HorizonsSlimeTests() {
    }

    private static <T extends Slime> T slime(GameTestHelper helper, EntityType<T> type, int size) {
        ServerLevel level = helper.getLevel();
        BlockPos p = helper.absolutePos(new BlockPos(0, 1, 1));
        T s = type.create(level);
        s.setNoAi(true);
        s.setNoGravity(true);
        s.setSize(size, true);
        s.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(s);
        return s;
    }

    private static Cow cowNear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos p = helper.absolutePos(new BlockPos(2, 1, 1));
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(cow);
        return cow;
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void volt_slime_damages_its_attacker_and_stops_when_it_is_gone(GameTestHelper helper) {
        VoltSlime volt = slime(helper, THPlanarBlocks.VOLT_SLIME.get(), 1);
        Cow cow = cowNear(helper);
        float before = cow.getHealth();
        volt.setLastHurtByMob(cow);
        List<ResourceLocation> zaps = new ArrayList<>();
        AABB box = helper.getBounds().inflate(3.0);
        ResourceLocation zap = BuiltInRegistries.SOUND_EVENT.getKey(TTSounds.ZAP.get());
        java.util.function.Consumer<PlayLevelSoundEvent.AtPosition> listener = e -> {
            if (e.getSound() != null && zap.equals(BuiltInRegistries.SOUND_EVENT.getKey(e.getSound().value())) && box.contains(e.getPosition())) {
                zaps.add(zap);
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listener);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(cow.getHealth() < before, "the attacker took no damage over 30 ticks");
            helper.assertTrue(cow.getLastDamageSource() != null && cow.getLastDamageSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC),
                    "the damage was not magic: " + cow.getLastDamageSource());
            helper.assertTrue(!zaps.isEmpty(), "no zap sound played");
            cow.discard();
            int seen = zaps.size();
            helper.runAfterDelay(20, () -> {
                NeoForge.EVENT_BUS.unregister(listener);
                helper.assertTrue(zaps.size() == seen, "the slime kept zapping after its attacker was gone");
                helper.assertTrue(volt.isAlive(), "the slime died");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void volt_slime_without_an_attacker_does_nothing(GameTestHelper helper) {
        VoltSlime volt = slime(helper, THPlanarBlocks.VOLT_SLIME.get(), 1);
        Cow cow = cowNear(helper);
        float before = cow.getHealth();
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(cow.getHealth() == before, "a bystander took damage: " + before + " -> " + cow.getHealth() + ", last damage " + cow.getLastDamageSource());
            helper.assertTrue(volt.isAlive(), "the slime died");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void med_slime_heals_a_hurt_player_by_size_plus_one_and_disappears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MedSlime med = slime(helper, THPlanarBlocks.MED_SLIME.get(), 2);
        FakePlayer player = new FakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("horizons-med-hurt".getBytes()), "h_med_hurt"));
        player.setPos(med.position());
        player.setHealth(4.0F);
        med.playerTouch(player);
        helper.assertTrue(player.getHealth() == 7.0F, "expected 7 health (4 + size 2 + 1), got " + player.getHealth());
        helper.assertTrue(med.isRemoved(), "the slime stayed");
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(level.getEntitiesOfClass(MedSlime.class, helper.getBounds().inflate(1.5)).isEmpty(), "the slime split or remained");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void med_slime_leaves_a_healthy_player_alone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MedSlime med = slime(helper, THPlanarBlocks.MED_SLIME.get(), 2);
        FakePlayer player = new FakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("horizons-med-full".getBytes()), "h_med_full"));
        player.setPos(med.position());
        med.playerTouch(player);
        helper.assertTrue(med.isAlive() && !med.isRemoved(), "the slime vanished for a healthy player");
        helper.assertTrue(player.getHealth() == player.getMaxHealth(), "health changed");
        helper.succeed();
    }

    private static <T extends Slime> void splits(GameTestHelper helper, EntityType<T> type, Class<T> cls) {
        ServerLevel level = helper.getLevel();
        T s = slime(helper, type, 4);
        s.kill();
        helper.runAfterDelay(30, () -> {
            List<T> kids = level.getEntitiesOfClass(cls, helper.getBounds().inflate(1.5));
            helper.assertTrue(kids.size() >= 2 && kids.size() <= 4, "expected 2 to 4 pieces of the same class, got " + kids.size());
            helper.assertTrue(kids.stream().allMatch(k -> k.getSize() == 2), "pieces are not half size");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void volt_slime_splits_into_volt_slimes(GameTestHelper helper) {
        splits(helper, THPlanarBlocks.VOLT_SLIME.get(), VoltSlime.class);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void med_slime_splits_into_med_slimes(GameTestHelper helper) {
        splits(helper, THPlanarBlocks.MED_SLIME.get(), MedSlime.class);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
    public static void spawn_eggs_exist_and_the_slimes_do_not_spawn_naturally(GameTestHelper helper) {
        for (String n : new String[] {"volt_slime", "med_slime"}) {
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumichorizons:" + n + "_spawn_egg"));
            helper.assertTrue(item instanceof SpawnEggItem egg && BuiltInRegistries.ENTITY_TYPE.getKey(egg.getType(item.getDefaultInstance())).getPath().equals(n),
                    n + " egg missing or wrong type");
        }
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (Biome b : biomes) {
            for (MobCategory cat : MobCategory.values()) {
                for (var data : b.getMobSettings().getMobs(cat).unwrap()) {
                    helper.assertTrue(data.type != THPlanarBlocks.VOLT_SLIME.get() && data.type != THPlanarBlocks.MED_SLIME.get(), "a biome spawns a Volt or Med Slime");
                }
            }
        }
        helper.succeed();
    }
}
