package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import dev.movingcastle.thaumicconcilium.entity.UpcomingHole;
import dev.movingcastle.thaumicconcilium.entity.mob.Dissolved;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S2 part 1, the Dissolved: stats, the damage gate, the rift-focus kill, armour-ignoring melee, and the hole warning entity. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS2DissolvedTests {
    private static final String BATCH = "concilium_s2_dissolved";

    private PhaseS2DissolvedTests() {
    }

    private static Dissolved dissolved(GameTestHelper helper, double x) {
        Dissolved d = helper.spawn(TCEntities.DISSOLVED.get(), new Vec3(x, 1, 1.5));
        d.setNoAi(true);
        return d;
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_stats(GameTestHelper helper) {
        Dissolved d = dissolved(helper, 1.5);
        if (d.getMaxHealth() != 60.0F) {
            helper.fail("max health " + d.getMaxHealth());
            return;
        }
        if (d.getAttributeValue(Attributes.ATTACK_DAMAGE) != 10.0) {
            helper.fail("attack " + d.getAttributeValue(Attributes.ATTACK_DAMAGE));
            return;
        }
        if (!d.getType().fireImmune() || !d.fireImmune()) {
            helper.fail("not fire immune");
            return;
        }
        if (d.getAmbientSoundInterval() != 100) {
            helper.fail("ambient interval " + d.getAmbientSoundInterval());
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_ignores_ordinary_damage(GameTestHelper helper) {
        Dissolved d = dissolved(helper, 1.5);
        ServerPlayer player = TestSupport.player(helper, "s2ordinary");
        var sources = helper.getLevel().damageSources();
        DamageSource[] ordinary = {sources.playerAttack(player), sources.magic(), sources.onFire(), sources.inFire(), sources.generic(),
                sources.mobAttack(helper.spawn(EntityType.HUSK, new Vec3(3.5, 1, 1.5)))};
        for (DamageSource source : ordinary) {
            d.hurt(source, 25.0F);
            if (d.getHealth() != 60.0F) {
                helper.fail(source.getMsgId() + " left health " + d.getHealth());
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_takes_void_and_wall(GameTestHelper helper) {
        var sources = helper.getLevel().damageSources();
        Dissolved a = dissolved(helper, 1.5);
        a.hurt(sources.fellOutOfWorld(), 7.0F);
        if (a.getHealth() != 53.0F) {
            helper.fail("out of world left " + a.getHealth());
            return;
        }
        Dissolved b = dissolved(helper, 3.5);
        b.hurt(sources.inWall(), 4.0F);
        if (b.getHealth() != 56.0F) {
            helper.fail("in wall left " + b.getHealth());
            return;
        }
        Dissolved c = dissolved(helper, 5.5);
        c.kill(); // kill() is genericKill with Float.MAX_VALUE
        if (!c.isDeadOrDying()) {
            helper.fail("kill() left " + c.getHealth());
            return;
        }
        helper.succeed();
    }

    private static SpellNode node(String part, SpellNode... children) {
        return new SpellNode(ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("thaumaturge", part)),
                Optional.<ResourceKey<IAspect>>empty(), new LinkedHashMap<>(), List.of(children));
    }

    private static ItemStack wandWith(SpellNode leaf) {
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(CastStyle.INSTANT, new SpellNode(Spell.ORIGIN, Optional.empty(), java.util.Map.of(),
                List.of(node("projectile", leaf)))));
        ItemStack wand = TestSupport.fullWand();
        ((ItemWand) wand.getItem()).socketFocus(wand, focus);
        return wand;
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_dies_to_rift_focus(GameTestHelper helper) {
        ServerPlayer player = TestSupport.player(helper, "s2rift");
        // a focus without the rift part: unharmed, the interaction passes
        Dissolved safe = dissolved(helper, 1.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, wandWith(node("fire")));
        var result = safe.interact(player, InteractionHand.MAIN_HAND);
        if (safe.getHealth() != 60.0F || result.consumesAction()) {
            helper.fail("a fire focus touched it: health " + safe.getHealth() + ", result " + result);
            return;
        }
        // an empty hand and a bare wand: unharmed
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        safe.interact(player, InteractionHand.MAIN_HAND);
        player.setItemInHand(InteractionHand.MAIN_HAND, TestSupport.fullWand());
        safe.interact(player, InteractionHand.MAIN_HAND);
        if (safe.getHealth() != 60.0F) {
            helper.fail("empty hand or bare wand hurt it: " + safe.getHealth());
            return;
        }
        // a focus whose spell contains the rift part
        Dissolved victim = dissolved(helper, 3.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, wandWith(node("rift")));
        var killed = victim.interact(player, InteractionHand.MAIN_HAND);
        if (!victim.isDeadOrDying() || !killed.consumesAction()) {
            helper.fail("a rift focus left it at " + victim.getHealth() + ", result " + killed);
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_melee_ignores_armour(GameTestHelper helper) {
        Dissolved d = dissolved(helper, 1.5);
        Husk target = helper.spawn(EntityType.HUSK, new Vec3(2.5, 1, 1.5));
        target.setNoAi(true);
        target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        float before = target.getHealth();
        d.doHurtTarget(target);
        float lost = before - target.getHealth();
        // out-of-world damage bypasses armour and does not scale with difficulty
        if (Math.abs(lost - 10.0F) > 0.01F) {
            helper.fail("a husk in diamond lost " + lost + ", expected 10");
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 400)
    public static void upcoming_hole_opens_host_hole(GameTestHelper helper) {
        BlockPos stone = new BlockPos(1, 2, 1);
        BlockPos chest = new BlockPos(6, 2, 1);
        helper.setBlock(stone, Blocks.STONE);
        helper.setBlock(chest, Blocks.CHEST);
        UpcomingHole over = helper.spawn(TCEntities.UPCOMING_HOLE.get(), new Vec3(1.5, 3.0, 1.5));
        UpcomingHole overChest = helper.spawn(TCEntities.UPCOMING_HOLE.get(), new Vec3(6.5, 3.0, 1.5));
        AtomicBoolean opened = new AtomicBoolean();
        // the hole restores its cell after 120 ticks, so wait for that too: nothing is left behind for the next test
        helper.succeedWhen(() -> {
            if (!opened.get()) {
                helper.assertTrue(over.isRemoved() && overChest.isRemoved(), "warning entities still alive at " + over.tickCount);
                helper.assertBlock(stone, b -> b == TTBlocks.HOLE.get(), () -> "stone below the entity is not a hole");
                opened.set(true);
            }
            helper.assertBlock(chest, b -> b == Blocks.CHEST, () -> "the chest below its entity was not spared");
            helper.assertBlock(stone, b -> b == Blocks.STONE, () -> "the hole has not restored the stone yet");
        });
    }

    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 100)
    public static void dissolved_drops_hole_on_target(GameTestHelper helper) {
        Dissolved d = dissolved(helper, 1.5);
        IronGolem golem = helper.spawn(EntityType.IRON_GOLEM, new Vec3(4.5, 1, 1.5));
        golem.setNoAi(true);
        d.setTarget(golem);
        d.tickCount = 195; // the level ticks it up to 200 within a few ticks
        helper.succeedWhen(() -> {
            AABB around = new AABB(golem.blockPosition()).inflate(1.0);
            List<UpcomingHole> found = helper.getLevel().getEntitiesOfClass(UpcomingHole.class, around);
            helper.assertTrue(!found.isEmpty(), "no UpcomingHole at the target yet, age " + d.tickCount);
            found.forEach(UpcomingHole::discard);
        });
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_gate_needs_rift_research(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var key = ResourceLocation.fromNamespaceAndPath("thaumaturge", "focus_rift");
        var player = TestSupport.player(helper, "s2gate");
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        var problems = new java.util.ArrayList<String>();
        if (Dissolved.naturalSpawnAllowed(level, pos)) {
            problems.add("allowed with no player near");
        }
        level.players().add(player);
        try {
            if (com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(player).hasCompleted(key)) {
                problems.add("the fresh player already has the research");
            }
            if (Dissolved.naturalSpawnAllowed(level, pos)) {
                problems.add("allowed without the research");
            }
            com.leclowndu93150.thaumaturge.content.research.ResearchManager.complete(player, key);
            if (!Dissolved.naturalSpawnAllowed(level, pos)) {
                problems.add("refused with the research and the player near");
            }
            player.setPos(pos.getX() + 300.0, pos.getY(), pos.getZ());
            if (Dissolved.naturalSpawnAllowed(level, pos)) {
                problems.add("allowed with the player 300 blocks away");
            }
        } finally {
            level.players().remove(player);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_drops_void_seeds(GameTestHelper helper) {
        var level = helper.getLevel();
        Dissolved d = dissolved(helper, 1.5);
        var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "entities/dissolved")));
        var problems = new java.util.ArrayList<String>();
        boolean sawZero = false;
        boolean sawFive = false;
        for (int i = 0; i < 400; i++) {
            var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, d)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, d.position())
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY);
            int seeds = 0;
            for (var stack : table.getRandomItems(params)) {
                if (stack.isEmpty()) {
                    continue; // a zero count rolls an empty stack, which the game never drops
                }
                if (stack.is(TTItems.VOID_SEED.get())) {
                    seeds += stack.getCount();
                } else {
                    problems.add("dropped " + stack);
                }
            }
            if (seeds > 5) {
                problems.add("dropped " + seeds + " void seeds");
                break;
            }
            sawZero |= seeds == 0;
            sawFive |= seeds == 5;
        }
        if (!sawZero || !sawFive) {
            problems.add("range not covered in 400 rolls: zero " + sawZero + ", five " + sawFive);
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void dissolved_spawn_data_present(GameTestHelper helper) {
        var problems = new java.util.ArrayList<String>();
        var access = helper.getLevel().registryAccess();
        var modifiers = access.registryOrThrow(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIERS);
        if (!modifiers.containsKey(ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "dissolved"))) {
            problems.add("biome modifier thaumicconcilium:dissolved is not loaded");
        }
        try (var in = dev.movingcastle.thaumicconcilium.ThaumicConcilium.class.getResourceAsStream(
                "/data/thaumicconcilium/thaumaturge/research_entry/dissolved.json")) {
            if (in == null) {
                problems.add("research entry dissolved is not in the pack");
            } else {
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
                var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, access);
                var parsed = com.leclowndu93150.thaumaturge.content.research.ResearchEntry.CODEC.parse(ops, json);
                if (parsed.error().isPresent()) {
                    problems.add("research entry does not decode: " + parsed.error().get().message());
                }
            }
        } catch (java.io.IOException e) {
            problems.add("read failed: " + e);
        }
        TestSupport.done(helper, problems);
    }
}
