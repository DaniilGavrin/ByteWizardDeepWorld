package ru.bytewizard.deepworld;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue EXTEND, MIGRATE, ASYNC, ADAPTIVE, LOG_CHUNKS;
    public static final ModConfigSpec.IntValue MIN_Y, RADIUS, WORKERS, CHANGES, SNAPSHOTS, TARGET_MSPT;

    static {
        var b = new ModConfigSpec.Builder();
        b.push("dimension");
        EXTEND = b.comment("Restart required. Never raises the minimum Y of the loaded definition.").define("enabled", true);
        MIN_Y = b.comment("Requested minimum Y, multiple of 16. Never change this to a shallower value in a migrated save.")
                .defineInRange("min_y", -1024, -2032, -64);
        b.pop();
        b.push("migration");
        MIGRATE = b.comment("Replace bedrock with stone only in Overworld, Y -64 through -59, after depth extension.").define("enabled", true);
        RADIUS = b.comment("2 = 5x5 loaded chunks around each player; never force loads chunks.").defineInRange("radius_chunks", 2, 0, 8);
        b.pop();
        b.push("performance");
        ASYNC = b.define("async_scanning", true);
        WORKERS = b.comment("Restart world to change pool size.").defineInRange("worker_threads", 2, 1, 8);
        CHANGES = b.defineInRange("max_block_changes_per_tick", 256, 1, 4096);
        SNAPSHOTS = b.defineInRange("max_snapshots_per_tick", 2, 1, 16);
        ADAPTIVE = b.define("adaptive_throttling", true);
        TARGET_MSPT = b.defineInRange("target_mspt", 40, 5, 50);
        b.pop();
        b.push("debug");
        LOG_CHUNKS = b.define("log_chunk_migration", false);
        b.pop();
        SPEC = b.build();
    }

    private Config() {}
}
