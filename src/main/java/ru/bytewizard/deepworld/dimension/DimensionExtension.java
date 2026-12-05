package ru.bytewizard.deepworld.dimension;

import net.minecraft.world.level.dimension.DimensionType;
import ru.bytewizard.deepworld.Config;
import ru.bytewizard.deepworld.DeepWorld;

public final class DimensionExtension {
    private DimensionExtension() {}

    public static DimensionType extend(DimensionType original) {
        // Registry construction must not proceed with guessed configuration.
        if (!Config.SPEC.isLoaded()) throw new IllegalStateException("DeepWorld common config not loaded before dimension registry");
        if (!Config.EXTEND.get()) return original;
        int target = Config.MIN_Y.get();
        if (Math.floorMod(target, 16) != 0) {
            throw new IllegalArgumentException("DeepWorld min_y must be a multiple of 16: " + target);
        }
        if (original.minY() <= target) {
            DeepWorld.LOGGER.debug("DeepWorld: existing min_y={} already satisfies target={}", original.minY(), target);
            return original;
        }
        int delta = original.minY() - target;
        int height = original.height() + delta;
        int logicalHeight = original.logicalHeight() + delta;
        // The vanilla constructor validates the legal coordinate range and height.
        var extended = new DimensionType(original.fixedTime(), original.hasSkyLight(),
                original.hasCeiling(), original.ultraWarm(), original.natural(), original.coordinateScale(),
                original.bedWorks(), original.respawnAnchorWorks(), target, height, logicalHeight,
                original.infiniburn(), original.effectsLocation(), original.ambientLight(), original.monsterSettings());
        DeepWorld.LOGGER.info("DeepWorld: extended Overworld type min_y {} -> {}, exclusive top remains {}",
                original.minY(), target, original.minY() + original.height());
        return extended;
    }
}
