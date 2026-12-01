package dev.movingcastle.packtest;

import dev.movingcastle.thaumicconcilium.entity.mob.Samurai;
import dev.movingcastle.thaumicconcilium.network.LightningArcPayload;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S1, the Samurai: the lightning arc payload now; the mob tests come in part 2. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS1SamuraiTests {
    private PhaseS1SamuraiTests() {
    }

    @GameTest(batch = "concilium_s1_samurai", template = "empty")
    public static void lightning_arc_codec_round_trips(GameTestHelper helper) {
        var original = new LightningArcPayload(new Vec3(1.5, 64.25, -3.0), new Vec3(10.0, 65.0, 7.5),
                LightningArcPayload.SAMURAI_COLOR, LightningArcPayload.SAMURAI_WIDTH);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        LightningArcPayload.STREAM_CODEC.encode(buf, original);
        var decoded = LightningArcPayload.STREAM_CODEC.decode(buf);
        if (!original.equals(decoded)) {
            helper.fail("decoded " + decoded + " but sent " + original);
            return;
        }
        if (buf.isReadable()) {
            helper.fail("bytes left over after decode");
            return;
        }
        helper.succeed();
    }

    private static final String BATCH = "concilium_s1_samurai";

    private static Samurai samurai(GameTestHelper helper, int variant, double x) {
        Samurai s = helper.spawn(TCEntities.SAMURAI.get(), new Vec3(x, 1, 1.5));
        s.setVariant(variant);
        return s;
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_stats_by_type(GameTestHelper helper) {
        Samurai s = samurai(helper, 1, 1.5);
        if (s.getMaxHealth() != 50.0F) {
            helper.fail("max health " + s.getMaxHealth());
            return;
        }
        if (s.getAttributeValue(Attributes.ARMOR) != 20.0) {
            helper.fail("armour " + s.getAttributeValue(Attributes.ARMOR));
            return;
        }
        CompoundTag tag = new CompoundTag();
        s.addAdditionalSaveData(tag);
        if (tag.getByte("Type") != 1) {
            helper.fail("saved Type " + tag.getByte("Type"));
            return;
        }
        Samurai other = samurai(helper, 0, 3.5);
        other.readAdditionalSaveData(tag);
        if (other.variant() != 1) {
            helper.fail("loaded variant " + other.variant());
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_divides_damage_by_type(GameTestHelper helper) {
        // magic bypasses armour, so the division is the only reduction: 35 / 3.5, 35 / 5, 35 / 10
        float[] expected = {40.0F, 43.0F, 46.5F};
        for (int v = 0; v < 3; v++) {
            Samurai s = samurai(helper, v, 1.5 + v);
            s.hurt(helper.getLevel().damageSources().magic(), 35.0F);
            if (Math.abs(s.getHealth() - expected[v]) > 0.01F) {
                helper.fail("type " + v + " health " + s.getHealth() + ", expected " + expected[v]);
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_kill_bypasses_divisor(GameTestHelper helper) {
        Samurai s = samurai(helper, 2, 1.5);
        s.kill();
        if (!s.isDeadOrDying()) {
            helper.fail("kill left it at " + s.getHealth());
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_melee_bonus_by_type(GameTestHelper helper) {
        // an iron golem has no armour; mob against mob is not scaled by difficulty (run on normal)
        float[] expected = {17.0F, 20.0F, 25.0F};
        for (int v = 0; v < 3; v++) {
            Samurai s = samurai(helper, v, 1.5);
            IronGolem golem = helper.spawn(EntityType.IRON_GOLEM, new Vec3(2.5, 1, 1.5));
            golem.setNoAi(true);
            float before = golem.getHealth();
            s.doHurtTarget(golem);
            float dealt = before - golem.getHealth();
            s.discard();
            golem.discard();
            if (Math.abs(dealt - expected[v]) > 0.01F) {
                helper.fail("type " + v + " dealt " + dealt + ", expected " + expected[v]);
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty", timeoutTicks = 120)
    public static void samurai_zaps_at_low_health(GameTestHelper helper) {
        Samurai s = samurai(helper, 0, 1.5);
        s.setHealth(10.0F);
        IronGolem golem = helper.spawn(EntityType.IRON_GOLEM, new Vec3(4.5, 1, 1.5));
        golem.setNoAi(true);
        s.setTarget(golem);
        helper.succeedWhen(() -> {
            // type 0 zaps for 2 * (0 + 1); nothing else hurts the golem while the Samurai backs off
            float lost = 100.0F - golem.getHealth();
            helper.assertTrue(lost >= 1.99F, "golem lost " + lost + " so far");
            helper.assertTrue(lost < 2.01F, "golem lost " + lost + ", expected exactly one zap of 2");
        });
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_allied_with_samurai(GameTestHelper helper) {
        Samurai a = samurai(helper, 0, 1.5);
        Samurai b = samurai(helper, 2, 3.5);
        Pig pig = helper.spawn(EntityType.PIG, new Vec3(5.5, 1, 1.5));
        if (!a.isAlliedTo(b) || a.isAlliedTo(pig)) {
            helper.fail("allied to samurai " + a.isAlliedTo(b) + ", allied to pig " + a.isAlliedTo(pig));
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_gate_needs_void_metal_research(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2));
        var key = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumaturge", "mat_stud_void");
        var player = TestSupport.player(helper, "s1gate");
        // a fake player is not in the level's player list: add it for the check, always remove it
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        var problems = new java.util.ArrayList<String>();
        if (Samurai.naturalSpawnAllowed(level, pos)) {
            problems.add("allowed with no player near");
        }
        level.players().add(player);
        try {
            if (com.leclowndu93150.thaumaturge.api.capability.PlayerResearchAccess.of(player).hasCompleted(key)) {
                problems.add("the fresh player already has the research");
            }
            if (Samurai.naturalSpawnAllowed(level, pos)) {
                problems.add("allowed without the research");
            }
            com.leclowndu93150.thaumaturge.content.research.ResearchManager.complete(player, key);
            if (!Samurai.naturalSpawnAllowed(level, pos)) {
                problems.add("refused with the research and the player near");
            }
            player.setPos(pos.getX() + 300.0, pos.getY(), pos.getZ());
            if (Samurai.naturalSpawnAllowed(level, pos)) {
                problems.add("allowed with the player 300 blocks away");
            }
        } finally {
            level.players().remove(player);
        }
        TestSupport.done(helper, problems);
    }

    private static java.util.List<net.minecraft.world.item.ItemStack> roll(GameTestHelper helper, Samurai s) {
        var level = helper.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.LOOT_TABLE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "entities/samurai")));
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, s)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, s.position())
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY);
        return table.getRandomItems(params);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_drops_by_type(GameTestHelper helper) {
        var problems = new java.util.ArrayList<String>();
        String[] nugget = {"thaumaturge:nugget_thaumium", "thaumaturge:nugget_void", "thaumaturge:nugget_void"};
        boolean sawBauble = false;
        for (int v = 0; v < 3; v++) {
            Samurai s = samurai(helper, v, 1.5);
            for (int i = 0; i < 60; i++) {
                int nuggets = 0;
                for (var stack : roll(helper, s)) {
                    String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    if (id.equals(nugget[v])) {
                        nuggets += stack.getCount();
                    } else if (id.equals("thaumaturge:ring_mundane") || id.equals("thaumaturge:amulet_mundane")) {
                        sawBauble = true;
                        if (stack.getCount() != 1) {
                            problems.add("type " + v + " bauble count " + stack.getCount());
                        }
                    } else {
                        problems.add("type " + v + " dropped " + id);
                    }
                }
                if (nuggets < 4 || nuggets > 13) {
                    problems.add("type " + v + " dropped " + nuggets + " nuggets of " + nugget[v]);
                    break;
                }
            }
        }
        if (!sawBauble) {
            problems.add("no ring or amulet in 180 rolls (chance 0.4)");
        }
        TestSupport.done(helper, problems);
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void samurai_spawn_data_present(GameTestHelper helper) {
        var problems = new java.util.ArrayList<String>();
        var access = helper.getLevel().registryAccess();
        var modifiers = access.registryOrThrow(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIERS);
        if (!modifiers.containsKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("thaumicconcilium", "samurai"))) {
            problems.add("biome modifier thaumicconcilium:samurai is not loaded");
        }
        try (var in = dev.movingcastle.thaumicconcilium.ThaumicConcilium.class.getResourceAsStream(
                "/data/thaumicconcilium/thaumaturge/research_entry/samurai.json")) {
            if (in == null) {
                problems.add("research entry samurai is not in the pack");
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
