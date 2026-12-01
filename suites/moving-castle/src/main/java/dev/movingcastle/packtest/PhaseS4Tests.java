package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.spell.part.SpellPart;
import dev.movingcastle.thaumicconcilium.ThaumicConcilium;
import com.leclowndu93150.thaumaturge.content.spell.casting.SpellCasting;
import com.leclowndu93150.thaumaturge.content.wands.ItemWand;
import dev.movingcastle.thaumicconcilium.entity.DistortionEffect;
import dev.movingcastle.thaumicconcilium.entity.WrathEffect;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import dev.movingcastle.thaumicconcilium.spell.FocusPresets;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import dev.movingcastle.thaumicconcilium.registry.TCEntities;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** S4, the restored effects: part 1, the Wrath sigil entity. */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class PhaseS4Tests {
    private static final String BATCH = "concilium_s4";

    private PhaseS4Tests() {
    }

    private static ResourceKey<SpellPart> part(String ns, String path) {
        return ResourceKey.create(SpellPart.REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static Spell wrathSpell() {
        SpellNode wrath = new SpellNode(part(ThaumicConcilium.MODID, "wrath_attraction"), Optional.empty(), Map.of(), List.of());
        return new Spell(CastStyle.INSTANT, new SpellNode(part("thaumaturge", "origin"), Optional.empty(), Map.of(), List.of(wrath)));
    }

    private static List<WrathEffect> sigils(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(WrathEffect.class, new AABB(pos).inflate(6.0));
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void wrath_cast_spawns_one_sigil(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestSupport.player(helper, "s4wrath");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 135.0F, 0.0F);
        Spells.cast(p, wrathSpell(), 1.0F);
        List<WrathEffect> found = sigils(level, pos);
        if (found.size() != 1) {
            helper.fail("expected one WrathEffect, found " + found.size());
            return;
        }
        WrathEffect e = found.get(0);
        if (e.getYRot() != p.getYRot() || e.burnout()) {
            helper.fail("yaw " + e.getYRot() + " vs " + p.getYRot() + ", burnout " + e.burnout());
            return;
        }
        e.discard();
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void wrath_sigil_ends_after_25_ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        WrathEffect e = TCEntities.WRATH_EFFECT.get().create(level);
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(e);
        helper.runAfterDelay(20, () -> {
            if (!e.isAlive()) {
                helper.fail("sigil gone by tick 20");
            }
        });
        helper.runAfterDelay(27, () -> {
            if (e.isAlive()) {
                helper.fail("sigil still alive at tick 27 (age " + e.age + ")");
                e.discard();
                return;
            }
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------- part 2: the Distortion field

    private static List<DistortionEffect> fields(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(DistortionEffect.class, new AABB(pos).inflate(6.0));
    }

    /** A fake player wearing the ring and holding a wand with the Spree focus, channelling (CHANNELED foci keep isUsingItem). */
    private static ServerPlayer channeller(GameTestHelper helper, BlockPos pos, ItemStack[] wandOut) {
        ServerPlayer p = TestSupport.player(helper, "s4spree");
        TestSupport.grantResearch(p);
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        CuriosApi.getCuriosInventory(p).flatMap(inv -> inv.getStacksHandler("ring"))
                .orElseThrow(() -> new IllegalStateException("no ring slot"))
                .getStacks().setStackInSlot(0, new ItemStack(TCItems.RING_OF_BLUSTERING_LIGHT.get()));
        ItemStack wand = TestSupport.fullWand();
        ItemStack focus = FocusPresets.ALCHEMIST_SPREE.stack();
        ((ItemWand) wand.getItem()).socketFocus(wand, focus);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        SpellCasting.use(p.level(), p, InteractionHand.MAIN_HAND, wand, focus);
        wandOut[0] = wand;
        return p;
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void spree_channel_spawns_one_field(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        ItemStack[] w = new ItemStack[1];
        ServerPlayer p = channeller(helper, pos, w);
        if (!p.isUsingItem()) {
            helper.fail("a CHANNELED focus did not keep the player using the item");
            return;
        }
        ItemWand wand = (ItemWand) w[0].getItem();
        for (int used = 1; used <= 40; used++) {
            wand.onUseTick(level, p, w[0], wand.getUseDuration(w[0], p) - used);
        }
        List<DistortionEffect> found = fields(level, pos);
        if (found.size() != 1) {
            var sum = com.leclowndu93150.thaumaturge.api.spell.Spells.analyze(FocusPresets.ALCHEMIST_SPREE.spell(), null, level.registryAccess(), p);
            helper.fail("expected one DistortionEffect after 40 channel ticks, found " + found.size() + "; using " + p.isUsingItem()
                    + ", ring " + dev.movingcastle.thaumicconcilium.item.RingOfBlusteringLight.isWornBy(p) + ", summary " + sum);
            return;
        }
        if (!p.getUUID().equals(found.get(0).ownerId())) {
            helper.fail("owner " + found.get(0).ownerId() + " vs " + p.getUUID());
            return;
        }
        found.get(0).discard();
        helper.succeed();
    }

    /**
     * A fake player is not in the level's player list, so the level cannot find it by UUID: this test drives the entity's tick rule
     * directly with a subclass that returns the fake player as owner (the entity's rule is "owner not using the Spree focus -> discard").
     */
    @GameTest(batch = BATCH, template = "empty")
    public static void field_ends_when_channel_stops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        ItemStack[] w = new ItemStack[1];
        ServerPlayer p = channeller(helper, pos, w);
        DistortionEffect field = new DistortionEffect(TCEntities.DISTORTION_EFFECT.get(), level) {
            @Override
            public net.minecraft.world.entity.player.Player owner() {
                return p;
            }
        };
        field.setOwner(p.getUUID());
        field.setPos(p.getX(), p.getY(), p.getZ());
        level.addFreshEntity(field);
        field.tick();
        if (!field.isAlive()) {
            helper.fail("field ended while the owner was still channelling");
            return;
        }
        p.stopUsingItem();
        field.tick();
        if (field.isAlive()) {
            helper.fail("field survived the end of the channel");
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void field_without_owner_discards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        DistortionEffect e = TCEntities.DISTORTION_EFFECT.get().create(level);
        e.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        level.addFreshEntity(e);
        helper.runAfterDelay(2, () -> {
            if (e.isAlive()) {
                e.discard();
                helper.fail("ownerless field still alive after 2 ticks");
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void wrath_burnout_round_trips(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WrathEffect e = TCEntities.WRATH_EFFECT.get().create(level);
        e.setBurnout(true);
        e.age = 12;
        CompoundTag tag = new CompoundTag();
        e.saveWithoutId(tag);
        WrathEffect back = TCEntities.WRATH_EFFECT.get().create(level);
        back.load(tag);
        if (!back.burnout() || back.age != 12) {
            helper.fail("burnout " + back.burnout() + ", age " + back.age);
            return;
        }
        helper.succeed();
    }

    @GameTest(batch = BATCH, template = "empty")
    public static void quicksilver_reactor_page_has_the_creature_construct(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("castlelib")) {
            helper.fail("castlelib is not loaded");
            return;
        }
        var entries = helper.getLevel().registryAccess()
                .registryOrThrow(com.leclowndu93150.thaumaturge.api.research.IResearchEntry.REGISTRY_KEY);
        var entry = entries.get(ResourceLocation.fromNamespaceAndPath(ThaumicConcilium.MODID, "quicksilver_reactor"));
        if (entry == null || entry.stages().isEmpty()) {
            helper.fail("quicksilver_reactor entry missing");
            return;
        }
        var c = entry.stages().get(0).construct();
        if (c.isEmpty()) {
            helper.fail("stage 0 has no construct");
            return;
        }
        var k = c.get();
        List<String> want = List.of("entity:thaumicconcilium:quicksilver_elemental", "thaumaturge:crucible");
        if (k.xSize() != 1 || k.ySize() != 2 || k.zSize() != 1 || !k.cells().equals(want)) {
            helper.fail("construct " + k.xSize() + "x" + k.ySize() + "x" + k.zSize() + " " + k.cells());
            return;
        }
        helper.succeed();
    }
}
