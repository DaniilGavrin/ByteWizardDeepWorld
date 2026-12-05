package ru.bytewizard.deepworld.dimension;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Prevent accidental contraction while this mod is installed. */
public final class DepthGuard {
    private DepthGuard() {}

    public static void check(MinecraftServer server) {
        var type = server.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
                .get(BuiltinDimensionTypes.OVERWORLD);
        if (type == null) throw new IllegalStateException("DeepWorld: missing Overworld dimension type");
        int min = type.minY(), top = min + type.height();
        var marker = server.getWorldPath(LevelResource.ROOT).resolve("deepworld-height.txt");
        try {
            if (Files.exists(marker)) {
                String[] parts = Files.readString(marker).trim().split("\\s+");
                if (parts.length != 2) throw new IllegalStateException("DeepWorld: invalid height marker " + marker);
                int oldMin = Integer.parseInt(parts[0]), oldTop = Integer.parseInt(parts[1]);
                if (min > oldMin || top < oldTop) {
                    throw new IllegalStateException("DeepWorld refuses to shrink saved height range ["
                            + oldMin + ", " + oldTop + ") to [" + min + ", " + top
                            + "). Restore the previous depth configuration/datapack or a complete backup.");
                }
                if (min == oldMin && top == oldTop) return;
            }
            if (min >= -64 && !Files.exists(marker)) return;
            var temporary = marker.resolveSibling(marker.getFileName() + ".tmp");
            Files.writeString(temporary, min + " " + top + "\n");
            try {
                Files.move(temporary, marker, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(temporary, marker, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("DeepWorld: cannot persist safe height range", ex);
        }
    }
}
