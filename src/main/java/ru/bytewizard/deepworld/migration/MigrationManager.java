package ru.bytewizard.deepworld.migration;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import ru.bytewizard.deepworld.Config;
import ru.bytewizard.deepworld.DeepWorld;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** All live world access is on the server thread. Workers only read private palette copies. */
public final class MigrationManager implements AutoCloseable {
    private static final int LOW = -64, HIGH = -59, REVISION = 1, MAX_PENDING = 32;
    private static final long TICK_BUDGET_NS = 2_000_000L;
    private final MinecraftServer server;
    private final ExecutorService workers;
    private final Map<Long, Job> jobs = new LinkedHashMap<>();
    private boolean paused;
    private long completed, changed, failures;

    public MigrationManager(MinecraftServer server) {
        this.server = server;
        var ids = new AtomicInteger();
        workers = Executors.newFixedThreadPool(Config.WORKERS.get(), task -> {
            Thread thread = new Thread(task, "DeepWorld-scanner-" + ids.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    public MinecraftServer server() { return server; }
    public boolean paused() { return paused; }
    public void setPaused(boolean value) { paused = value; }
    public int pending() { return jobs.size(); }
    public long completed() { return completed; }
    public long changed() { return changed; }
    public long failures() { return failures; }

    private static boolean eligible(ServerLevel level) {
        // Never remove the actual bottom of an unextended world.
        return level.getMinBuildHeight() < LOW && level.getMaxBuildHeight() > HIGH;
    }

    public void tick() {
        if (paused || !Config.MIGRATE.get()) return;
        ServerLevel level = server.overworld();
        if (!eligible(level)) return;
        long deadline = System.nanoTime() + TICK_BUDGET_NS;
        int budget = Config.CHANGES.get();
        int snapshotBudget = Config.SNAPSHOTS.get();
        if (Config.ADAPTIVE.get() && server.getAverageTickTimeNanos() > Config.TARGET_MSPT.get() * 1_000_000L) {
            budget = Math.max(1, budget / 4);
            snapshotBudget = 1;
            deadline = System.nanoTime() + TICK_BUDGET_NS / 4;
        }
        apply(level, budget, deadline);
        if (jobs.size() >= MAX_PENDING || System.nanoTime() >= deadline) return;

        int radius = Config.RADIUS.get();
        Set<ChunkPos> candidates = new LinkedHashSet<>();
        for (ServerPlayer player : level.players()) {
            ChunkPos center = player.chunkPosition();
            for (int ring = 0; ring <= radius; ring++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    for (int dx = -ring; dx <= ring; dx++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) == ring)
                            candidates.add(new ChunkPos(center.x + dx, center.z + dz));
                    }
                }
            }
        }
        for (ChunkPos pos : candidates) {
            if (snapshotBudget <= 0 || jobs.size() >= MAX_PENDING || System.nanoTime() >= deadline) break;
            if (jobs.containsKey(pos.toLong())) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null || isDone(chunk)) continue;
            snapshotBudget--;
            LevelChunkSection section = chunk.getSection(level.getSectionIndex(LOW));
            if (!section.maybeHas(state -> state.is(Blocks.BEDROCK))) {
                finish(chunk);
                continue;
            }
            PalettedContainer<BlockState> copy = section.getStates().copy();
            CompletableFuture<int[]> result = Config.ASYNC.get()
                    ? CompletableFuture.supplyAsync(() -> scan(copy), workers)
                    : CompletableFuture.completedFuture(scan(copy));
            jobs.put(pos.toLong(), new Job(chunk, result));
        }
    }

    private static int[] scan(PalettedContainer<BlockState> copy) {
        int[] positions = new int[(HIGH - LOW + 1) * 256];
        int count = 0;
        for (int y = 0; y <= HIGH - LOW; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (copy.get(x, y, z).is(Blocks.BEDROCK)) positions[count++] = (y << 8) | (z << 4) | x;
                }
            }
        }
        return Arrays.copyOf(positions, count);
    }

    private void apply(ServerLevel level, int budget, long deadline) {
        var iterator = jobs.values().iterator();
        var pos = new BlockPos.MutableBlockPos();
        while (iterator.hasNext() && budget > 0 && System.nanoTime() < deadline) {
            Job job = iterator.next();
            ChunkPos cp = job.chunk.getPos();
            if (level.getChunkSource().getChunkNow(cp.x, cp.z) != job.chunk) {
                job.result.cancel(false);
                iterator.remove();
                continue;
            }
            if (!job.result.isDone()) continue;
            if (job.positions == null) {
                try {
                    job.positions = job.result.join();
                } catch (CompletionException | CancellationException ex) {
                    failures++;
                    DeepWorld.LOGGER.warn("DeepWorld: scan failed at {}", cp, ex);
                    iterator.remove();
                    continue;
                }
            }
            while (job.cursor < job.positions.length && budget > 0 && System.nanoTime() < deadline) {
                int packed = job.positions[job.cursor++];
                pos.set(cp.getMinBlockX() + (packed & 15), LOW + (packed >>> 8),
                        cp.getMinBlockZ() + ((packed >>> 4) & 15));
                budget--;
                // Revalidate the live block; never overwrite a player's intervening edits.
                if (level.getBlockState(pos).is(Blocks.BEDROCK)) {
                    if (level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL)) changed++;
                    else job.retry = true;
                }
            }
            if (job.cursor == job.positions.length) {
                if (!job.retry) finish(job.chunk);
                iterator.remove();
            }
        }
    }

    private static boolean isDone(LevelChunk chunk) {
        return chunk.hasData(DeepWorld.MIGRATION_REVISION)
                && chunk.getData(DeepWorld.MIGRATION_REVISION) == REVISION;
    }

    private void finish(LevelChunk chunk) {
        chunk.setData(DeepWorld.MIGRATION_REVISION, REVISION);
        chunk.setUnsaved(true);
        completed++;
        if (Config.LOG_CHUNKS.get()) DeepWorld.LOGGER.info("DeepWorld: migrated chunk {}", chunk.getPos());
    }

    public int rescan(ServerLevel level, ChunkPos center) {
        if (level != server.overworld() || !eligible(level)) return 0;
        int count = 0;
        int r = Config.RADIUS.get();
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(center.x + dx, center.z + dz);
            if (chunk == null) continue;
            Job job = jobs.remove(chunk.getPos().toLong());
            if (job != null) job.result.cancel(false);
            chunk.removeData(DeepWorld.MIGRATION_REVISION);
            chunk.setUnsaved(true);
            count++;
        }
        return count;
    }

    @Override public void close() {
        for (Job job : jobs.values()) job.result.cancel(false);
        jobs.clear();
        workers.shutdownNow();
    }

    private static final class Job {
        final LevelChunk chunk;
        final CompletableFuture<int[]> result;
        int[] positions;
        int cursor;
        boolean retry;
        Job(LevelChunk chunk, CompletableFuture<int[]> result) {
            this.chunk = chunk;
            this.result = result;
        }
    }
}
