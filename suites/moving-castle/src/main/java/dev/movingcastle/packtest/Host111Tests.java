package dev.movingcastle.packtest;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.api.spell.CastStyle;
import com.leclowndu93150.thaumaturge.api.spell.Spell;
import com.leclowndu93150.thaumaturge.api.spell.SpellNode;
import com.leclowndu93150.thaumaturge.api.spell.Spells;
import com.leclowndu93150.thaumaturge.api.warp.WarpHelper;
import com.leclowndu93150.thaumaturge.api.warp.WarpType;
import com.leclowndu93150.thaumaturge.content.taint.ecology.TaintBiomeManager;
import com.leclowndu93150.thaumaturge.content.taint.ecology.TaintBlooms;
import com.leclowndu93150.thaumaturge.content.wands.WandVisHelper;
import com.leclowndu93150.thaumaturge.data.worldgen.biome.TTBiomes;
import com.leclowndu93150.thaumaturge.network.effect.ClientboundStreamEffectPayload;
import com.leclowndu93150.thaumaturge.network.effect.StreamEffectKind;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTItems;
import com.mojang.authlib.GameProfile;
import dev.movingcastle.thaumicbases.api.bracelet.BraceletApi;
import dev.movingcastle.thaumicconcilium.item.RingOfBlusteringLight;
import dev.movingcastle.thaumicconcilium.registry.TCItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.SlotContext;

/** Concilium against Thaumaturge 1.1.1: what the host update changed under it (docs/thaumaturge-api.md, "Changes in 1.1.1"). */
@GameTestHolder(PackTest.MODID)
@PrefixGameTestTemplate(false)
public final class Host111Tests {
    private static final String BATCH = "conc_host111";

    private Host111Tests() {
    }

    private static boolean biomeIs(ServerLevel level, BlockPos pos, ResourceKey<Biome> biome) {
        return level.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ())).is(biome);
    }

    /** A bracelet by kind id ({@code thaumicbases:void}, {@code thaumicconcilium:eldritch}): the item {@code <ns>:<path>_bracelet}. */
    private static ItemStack bracelet(String kind) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.parse(kind);
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bracelet")));
    }

    /** Every primal half a vis short of full. */
    private static void almostFill(ItemStack wand) {
        WandVisHelper.fill(wand);
        for (ResourceKey<IAspect> primal : TTAspects.PRIMALS) {
            WandVisHelper.addRealVis(wand, primal, -50, true);
        }
    }

    private static long full(ItemStack wand) {
        return TTAspects.PRIMALS.stream().filter(p -> WandVisHelper.getVis(wand, p) == WandVisHelper.getMaxVis(wand)).count();
    }

    /** The Ring of Blustering Light and the warp rod top up a wand's last partial vis, as the original did. */
    @GameTest(template = "empty", batch = BATCH)
    public static void ring_and_warp_rod_top_up_the_last_partial_vis(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ServerPlayer player = TestSupport.player(helper, "host111vis");
        ItemStack wand = bracelet("thaumicbases:iron");
        almostFill(wand);
        player.getInventory().setItem(0, wand);
        player.tickCount = 3;
        ItemStack ring = new ItemStack(TCItems.RING_OF_BLUSTERING_LIGHT.get());
        ((RingOfBlusteringLight) ring.getItem()).curioTick(new SlotContext("ring", player, 0, false, true), ring);
        if (full(wand) != 1) {
            problems.add("one ring tick filled " + full(wand) + " primals of a wand half a vis short, expected 1");
        }
        ItemStack warp = bracelet("thaumicconcilium:eldritch");
        almostFill(warp);
        WarpHelper.addWarp(player, 100, WarpType.PERMANENT);
        player.tickCount = 0;   // a multiple of every recharge period
        WandVisHelper.getParts(warp).rod().onUpdate().onUpdate(warp, player);
        if (full(warp) != TTAspects.PRIMALS.size()) {
            problems.add("the warp rod filled " + full(warp) + " of " + TTAspects.PRIMALS.size() + " primals half a vis short");
        }
        TestSupport.done(helper, problems);
    }

    /** A player whose connection records what is sent to it. */
    private static ServerPlayer listener(GameTestHelper helper, List<Packet<?>> sent) {
        ServerPlayer player = TestSupport.player(helper, "host111beam");
        GameProfile profile = new GameProfile(UUID.randomUUID(), "host111listen");
        new ServerGamePacketListenerImpl(helper.getLevel().getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet) {
                sent.add(packet);
            }
        };
        return player;
    }

    private static long beamStops(List<Packet<?>> sent, ServerPlayer caster) {
        return sent.stream().filter(p -> p instanceof ClientboundCustomPayloadPacket c
                && c.payload() instanceof ClientboundStreamEffectPayload effect && effect.kind() == StreamEffectKind.BEAM_STOP
                && effect.entityId() == caster.getId()).count();
    }

    /** The server's own player list ({@code getPlayers()} is a read-only view). */
    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> playerList(GameTestHelper helper) {
        try {
            java.lang.reflect.Field field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            return (List<ServerPlayer>) field.get(helper.getLevel().getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Ending a channel held with the cast key tells nearby clients to stop its beams, as letting go of a wand does. */
    @GameTest(template = "empty", batch = BATCH)
    public static void ending_a_keyed_channel_stops_its_beams(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        List<Packet<?>> sent = new ArrayList<>();
        ServerPlayer player = listener(helper, sent);
        ItemStack focus = new ItemStack(TTItems.FOCUS_3.get());
        Spells.setSpell(focus, new Spell(CastStyle.CHANNELED, new SpellNode(Spell.ORIGIN, Optional.empty(), Map.of(), List.of())));
        ItemStack bracelet = bracelet("thaumicbases:void");
        WandVisHelper.fill(bracelet);
        ((com.leclowndu93150.thaumaturge.content.wands.ItemWand) bracelet.getItem()).socketFocus(bracelet, focus);
        player.setItemInHand(InteractionHand.OFF_HAND, bracelet);
        // the broadcast reaches players on the server's list: join it for this tick only
        List<ServerPlayer> online = playerList(helper);
        online.add(player);
        try {
            BraceletApi.press(player);
            BraceletApi.release(player);
            if (beamStops(sent, player) != 1) {
                problems.add("letting go of the cast key sent " + beamStops(sent, player) + " beam stops, expected 1");
            }
            sent.clear();
            BraceletApi.press(player);
            BraceletApi.cancel(player);
            if (beamStops(sent, player) != 1) {
                problems.add("a cancelled channel sent " + beamStops(sent, player) + " beam stops, expected 1");
            }
        } finally {
            online.remove(player);
        }
        TestSupport.done(helper, problems);
    }
}
