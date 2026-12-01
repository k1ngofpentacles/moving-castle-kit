package dev.movingcastle.packtest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import velrondevs.botania.api.BotaniaCapabilities;
import velrondevs.botania.api.mana.ManaPool;
import velrondevs.botania.api.mana.ManaReceiver;

/** The Botania types the mana pond tests touch (cycle 3), kept out of the test class. Only call with Botania loaded. */
final class PondAccess {
    private PondAccess() {
    }

    static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("botania", path));
    }

    /** Mana held by the Botania block entity at the position (a spreader or a pool), or -1 if it is not a receiver. */
    static int manaAt(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof ManaReceiver r ? r.getCurrentMana() : -1;
    }

    /** What the pond block answers to the mana-receiver query: {current mana, full ? 1 : 0, bursts ? 1 : 0, isPool ? 1 : 0}, or null. */
    static int[] receiverState(ServerLevel level, BlockPos pos, Direction side) {
        ManaReceiver r = level.getCapability(BotaniaCapabilities.MANA_RECEIVER, pos, side);
        return r == null ? null : new int[] {r.getCurrentMana(), r.isFull() ? 1 : 0, r.canReceiveManaFromBursts() ? 1 : 0, r instanceof ManaPool ? 1 : 0};
    }

    /** Pushes mana into the pond through the capability. Returns false without one. */
    static boolean push(ServerLevel level, BlockPos pos, Direction side, int mana) {
        ManaReceiver r = level.getCapability(BotaniaCapabilities.MANA_RECEIVER, pos, side);
        if (r == null) {
            return false;
        }
        r.receiveMana(mana);
        return true;
    }

    /** What a spreader does each tick: reads the pool's mana, then removes that much (up to {@code max}) through the capability. Returns the amount taken. */
    static int draw(ServerLevel level, BlockPos pos, Direction side, int max) {
        ManaReceiver r = level.getCapability(BotaniaCapabilities.MANA_RECEIVER, pos, side);
        if (!(r instanceof ManaPool pool)) {
            return -1;
        }
        int take = Math.min(pool.getCurrentMana(), max);
        pool.receiveMana(-take);
        return take;
    }
}
