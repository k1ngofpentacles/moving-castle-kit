package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.AspectDataMaps;
import com.leclowndu93150.thaumaturge.content.taint.entity.TaintInfection;
import dev.visfox.forbiddenreforged.FmItems;
import dev.visfox.forbiddenreforged.FmSpawnerMobs;
import dev.visfox.forbiddenreforged.MobCrystalItem;
import dev.visfox.forbiddenreforged.FmEnchantmentEffects;
import dev.visfox.forbiddenreforged.core.block.WrathCageSpawnBehavior;
import dev.visfox.forbiddenreforged.core.block.WrathCageState;
import dev.visfox.forbiddenreforged.core.model.ContentId;
import dev.visfox.forbiddenreforged.integration.api.HostAdapterRegistry;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Forbidden Magic 0.2.5 number fixes (docs/design/fm-number-checks-decisions.md): Wrath as a vanilla damage effect (Q1),
 * Educational on the mob's base xpReward (Q2), the five tainted imprints (Q3). Batch {@code fm_numbers}.
 */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class FmNumberFixTests {
    private static final String BATCH = "fm_numbers";
    private static final String[] TAINTED = {"pig", "sheep", "cow", "chicken", "villager"};

    private FmNumberFixTests() {
    }

    private static ResourceKey<Enchantment> key(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("forbiddenmagic", path));
    }

    private static ItemStack enchanted(ServerLevel level, ItemStack stack, String path, int lvl) {
        var holder = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key(path));
        stack.enchant(holder, lvl);
        return stack;
    }

    /** A real (non-Fake) ServerPlayer without a connection: the fork imprint handler ignores FakePlayers. */
    private static ServerPlayer realPlayer(ServerLevel level, String name) {
        ServerPlayer p = new ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name),
                net.minecraft.server.level.ClientInformation.createDefault());
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return p;
    }

    private static int xpReward(Mob mob) throws Exception {
        Field f = Mob.class.getDeclaredField("xpReward");
        f.setAccessible(true);
        return f.getInt(mob);
    }

    /** Q1: the wrath JSON carries the damage effect and the vanilla pipeline adds 1.25 x level. */
    @GameTest(template = "empty", batch = BATCH)
    public static void wrath_is_a_vanilla_damage_effect(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        var holder = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key("wrath"));
        if (holder.value().effects().isEmpty()) {
            problems.add("wrath has no effect components");
        }
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2, 2, 2)));
        for (int lvl : new int[] {1, 5}) {
            ItemStack sword = enchanted(level, new ItemStack(Items.DIAMOND_SWORD), "wrath", lvl);
            float out = EnchantmentHelper.modifyDamage(level, sword, zombie, level.damageSources().generic(), 10.0F);
            float expect = 10.0F + 1.25F * lvl;
            if (Math.abs(out - expect) > 0.001F) {
                problems.add("wrath " + lvl + ": 10 -> " + out + " (expected " + expect + ")");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Q2: the math, then the real event path for a zombie (xpReward 5) and a pig (xpReward 0). */
    @GameTest(template = "empty", batch = BATCH)
    public static void educational_uses_base_experience(GameTestHelper helper) throws Exception {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        int math = FmEnchantmentEffects.educationalExperience(7, 5, 2);
        if (math != 37) {
            problems.add("educationalExperience(7, 5, 2) = " + math + " (expected 37)");
        }
        ServerPlayer player = TestSupport.player(helper, "fmnum_edu");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                enchanted(level, new ItemStack(Items.DIAMOND_SWORD), "educational", 2));
        Zombie zombie = EntityType.ZOMBIE.create(level);
        Pig pig = EntityType.PIG.create(level);
        int zr = xpReward(zombie);
        if (zr != 5) {
            problems.add("zombie xpReward " + zr + " (expected 5)");
        }
        if (xpReward(pig) != 0) {
            problems.add("pig xpReward " + xpReward(pig) + " (expected 0)");
        }
        var zombieEvent = new LivingExperienceDropEvent(zombie, player, 5);
        NeoForge.EVENT_BUS.post(zombieEvent);
        if (zombieEvent.getDroppedExperience() != 5 + 3 * 5 * 2) {
            problems.add("zombie experience " + zombieEvent.getDroppedExperience() + " (expected 35)");
        }
        var pigEvent = new LivingExperienceDropEvent(pig, player, 2);
        NeoForge.EVENT_BUS.post(pigEvent);
        if (pigEvent.getDroppedExperience() != 2) {
            problems.add("pig experience " + pigEvent.getDroppedExperience() + " (expected 2, no bonus)");
        }
        TestSupport.done(helper, problems);
    }

    /** Q3: the five pseudo ids resolve to their vanilla type and the vitium aspect. */
    @GameTest(template = "empty", batch = BATCH)
    public static void tainted_pseudo_ids_resolve(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        for (String name : TAINTED) {
            String id = "forbiddenmagic:tainted_" + name;
            if (!FmSpawnerMobs.ids().contains(id)) {
                problems.add(id + " not in the imprint list");
            }
            String base = FmSpawnerMobs.baseId(id);
            if (!base.equals("minecraft:" + name) || !net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .containsKey(ResourceLocation.parse(base))) {
                problems.add(id + " base type " + base);
            }
            ContentId aspect = FmSpawnerMobs.aspectId(id);
            if (aspect == null) {
                problems.add(id + " has no aspect");
            } else if (!aspect.toString().endsWith(":vitium")) {
                problems.add(id + " aspect " + aspect + " (expected vitium, host form follows TtAspects)");
            }
        }
        TestSupport.done(helper, problems);
    }

    /** Q3: a cage set to tainted_pig spawns a tainted pig on Normal difficulty. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void cage_spawns_a_tainted_pig(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 2));
        ServerPlayer near = realPlayer(level, "fmnum_cage");
        near.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        level.players().add(near);
        WrathCageState state = new WrathCageState();
        state.setMobId("forbiddenmagic:tainted_pig");
        for (int i = 0; i < 6; i++) {
            WrathCageSpawnBehavior.spawnRound(level, pos, state, 0);
        }
        List<Pig> pigs = level.getEntitiesOfClass(Pig.class, WrathCageSpawnBehavior.nearbyBounds(pos).inflate(2));
        if (pigs.isEmpty()) {
            problems.add("no pig spawned by the cage (player in range? collision?)");
        }
        for (Pig pig : pigs) {
            if (!HostAdapterRegistry.requireEntityClassification().isTaintedMob(pig)) {
                problems.add("a spawned pig is not tainted");
            }
        }
        // A plain pig imprint spawns plain pigs.
        pigs.forEach(Entity::discard);
        state.setMobId("minecraft:pig");
        for (int i = 0; i < 6; i++) {
            WrathCageSpawnBehavior.spawnRound(level, pos, state, 0);
        }
        for (Pig pig : level.getEntitiesOfClass(Pig.class, WrathCageSpawnBehavior.nearbyBounds(pos).inflate(2))) {
            if (HostAdapterRegistry.requireEntityClassification().isTaintedMob(pig)) {
                problems.add("a plain-imprint pig is tainted");
            }
            pig.discard();
        }
        level.players().remove(near);
        TestSupport.done(helper, problems);
    }

    /** Q3: a fork kill of a tainted pig imprints the pseudo id; an untainted pig imprints minecraft:pig. */
    @GameTest(template = "empty", batch = BATCH)
    public static void fork_kill_imprints_tainted_pig(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerLevel level = helper.getLevel();
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        ServerPlayer player = realPlayer(level, "fmnum_fork");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(FmItems.DIABOLIST_FORK.get()));
        Pig plain = EntityType.PIG.create(level);
        Pig tainted = EntityType.PIG.create(level);
        for (Pig pig : new Pig[] {plain, tainted}) {
            pig.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2, 2, 2)));
            level.addFreshEntity(pig);
        }
        TaintInfection.tryInfect(level, tainted);
        if (!HostAdapterRegistry.requireEntityClassification().isTaintedMob(tainted)) {
            problems.add("could not taint the test pig");
        }
        String[] expect = {"minecraft:pig", "forbiddenmagic:tainted_pig"};
        Pig[] pigs = {plain, tainted};
        for (int i = 0; i < 2; i++) {
            player.getInventory().clearContent();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(FmItems.DIABOLIST_FORK.get()));
            player.getInventory().setItem(1, new ItemStack(FmItems.MOB_CRYSTAL.get()));
            var event = new LivingDropsEvent(pigs[i], level.damageSources().playerAttack(player), new ArrayList<ItemEntity>(), true);
            NeoForge.EVENT_BUS.post(event);
            String got = MobCrystalItem.mob(player.getInventory().getItem(1));
            if (!expect[i].equals(got)) {
                problems.add("kill of pig " + i + " imprinted " + got + " (expected " + expect[i] + ")");
            }
        }
        plain.discard();
        tainted.discard();
        TestSupport.done(helper, problems);
    }
}
