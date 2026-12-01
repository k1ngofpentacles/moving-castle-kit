package dev.movingcastle.packtest;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Keeps a ring of chunks around every GameTest plot entity-ticking.
 *
 * <p>GameTest force-loads only the chunks its structure box touches. A mob that wanders over the box edge ends up in a
 * neighbouring chunk that is loaded but not entity-ticking (its ticket level is one too high), so it freezes: its
 * effects and AI counters stop while the test clock runs on, and a test that waits on them times out. Proved by
 * logging a pig's tickCount against the test tick (it stopped at 336 while the test ran to 400, the pig having stepped
 * across a chunk border). Each forced chunk gets a region ticket reaching {@link #MARGIN} chunks further; when the
 * runner un-forces the batch's chunks the tickets are removed, and the next batch's get theirs.
 *
 * <p><b>The ring is settled before the next tick.</b> A ticket only asks: the chunks behind it are generated and promoted on
 * worker threads, in wall-clock time, while a GameTest server runs its ticks back to back (a batch of 400-tick tests is over
 * in a quarter of a second). A test used to start, and often finish, before the ring around a new plot was live, unless an
 * earlier batch happened to have loaded those chunks. An entity added there was not accessible (no lookup found it) and
 * did not tick: the 5c rite tests failed whenever their second row sat at chunk-local z 9 to 11
 * (docs/design/5d-rite-flake.md). So after changing the tickets this blocks the server thread, running chunk tasks, until
 * every chunk of the ring is entity-ticking and every chunk the tickets reach is loaded. Tests start a tick
 * later at the earliest, with their surroundings live whatever ran before them.
 */
@EventBusSubscriber(modid = PackTest.MODID)
public final class TestChunkMargin {
    /** Chunks of margin around the forced ones; a boss wandering 16 blocks per waypoint stays inside. */
    private static final int MARGIN = 2;
    /** Region ticket distance 2 is entity-ticking for its own chunk; each further step reaches one chunk more. */
    private static final int DISTANCE = 2 + MARGIN;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("packtest_margin", Comparator.comparingLong(ChunkPos::toLong));
    private static final LongSet held = new LongOpenHashSet();
    /** The longest the server thread waits for the ring (wall clock); far more than a ring of flat chunks needs. */
    private static final long SETTLE_NANOS = 10_000_000_000L;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("packtest");

    private TestChunkMargin() {
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        LongSet forced = level.getForcedChunks();
        if (forced.equals(held)) {
            return;
        }
        LongSet wanted = new LongOpenHashSet(forced);
        for (long key : new LongOpenHashSet(held)) {
            if (!wanted.contains(key)) {
                ChunkPos pos = new ChunkPos(key);
                level.getChunkSource().removeRegionTicket(TICKET, pos, DISTANCE, pos);
                held.remove(key);
            }
        }
        for (long key : wanted) {
            if (held.add(key)) {
                ChunkPos pos = new ChunkPos(key);
                level.getChunkSource().addRegionTicket(TICKET, pos, DISTANCE, pos);
            }
        }
        // the chunk source's own task queue, pumped here: the server's managedBlock skips chunk tasks when the tick is out of time
        long deadline = System.nanoTime() + SETTLE_NANOS;
        while (!settled(level) && System.nanoTime() < deadline) {
            if (!level.getChunkSource().pollTask()) {
                java.util.concurrent.locks.LockSupport.parkNanos(100_000L);
            }
        }
        if (!settled(level)) {
            LOG.warn("Pack test: the chunk ring around {} forced chunks was not live after {} s; tests that use space outside their template may misbehave",
                    held.size(), SETTLE_NANOS / 1_000_000_000L);
        }
    }

    /** The margin in chunks, for the test that checks it. */
    public static int margin() {
        return MARGIN;
    }

    /** Every chunk within {@link #MARGIN} of a forced one ticks entities (so they are accessible too); every chunk the tickets reach is loaded. */
    private static boolean settled(ServerLevel level) {
        for (long key : held) {
            int cx = ChunkPos.getX(key);
            int cz = ChunkPos.getZ(key);
            for (int dx = -DISTANCE; dx <= DISTANCE; dx++) {
                for (int dz = -DISTANCE; dz <= DISTANCE; dz++) {
                    ChunkPos pos = new ChunkPos(cx + dx, cz + dz);
                    if (!level.getChunkSource().hasChunk(pos.x, pos.z)) {
                        return false;
                    }
                    if (Math.max(Math.abs(dx), Math.abs(dz)) <= MARGIN && !level.isPositionEntityTicking(pos.getWorldPosition())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
