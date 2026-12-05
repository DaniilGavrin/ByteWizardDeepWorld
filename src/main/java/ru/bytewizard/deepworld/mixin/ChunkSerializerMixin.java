package ru.bytewizard.deepworld.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {
    @WrapMethod(method = "read")
    private static ProtoChunk deepworld$rebase(ServerLevel level, PoiManager poi, RegionStorageInfo info,
            ChunkPos pos, CompoundTag tag, Operation<ProtoChunk> original) {
        if (!level.dimension().equals(Level.OVERWORLD) || !tag.contains("yPos", Tag.TAG_INT)) {
            return original.call(level, poi, info, pos, tag);
        }
        int saved = tag.getInt("yPos");
        int current = level.getMinSection();
        if (saved <= current) return original.call(level, poi, info, pos, tag);

        // Only migrate modern fully generated chunks. Legacy datafixer/retrogen and
        // incomplete generation require separate acceptance testing.
        if (!"minecraft:full".equals(tag.getString("Status"))) {
            return original.call(level, poi, info, pos, tag);
        }
        int shift = saved - current;
        if (shift > level.getSectionsCount()) throw new IllegalStateException("DeepWorld: invalid section offset in " + pos);
        CompoundTag copy = tag.copy();
        // Heightmaps are relative to the minimum Y; let vanilla reconstruct them.
        copy.remove("Heightmaps");
        copy.putBoolean("isLightOn", false);
        if (copy.contains("PostProcessing", Tag.TAG_LIST)) {
            ListTag old = copy.getList("PostProcessing", Tag.TAG_LIST);
            ListTag shifted = new ListTag();
            for (int i = 0; i < shift; i++) shifted.add(new ListTag());
            for (Tag item : old) shifted.add(item.copy());
            if (shifted.size() > level.getSectionsCount()) {
                throw new IllegalStateException("DeepWorld: invalid PostProcessing length in " + pos);
            }
            copy.put("PostProcessing", shifted);
        }
        // UpgradeData.Indices is keyed by zero-based section index.
        if (copy.contains("UpgradeData", Tag.TAG_COMPOUND)) {
            CompoundTag upgrade = copy.getCompound("UpgradeData");
            if (upgrade.contains("Indices", Tag.TAG_COMPOUND)) {
                CompoundTag indices = upgrade.getCompound("Indices");
                CompoundTag shifted = new CompoundTag();
                for (String key : indices.getAllKeys()) {
                    int index = Integer.parseInt(key) + shift;
                    if (index < 0 || index >= level.getSectionsCount()) {
                        throw new IllegalStateException("DeepWorld: invalid UpgradeData index in " + pos);
                    }
                    shifted.put(Integer.toString(index), indices.get(key).copy());
                }
                upgrade.put("Indices", shifted);
            }
        }
        copy.putInt("yPos", current);
        ProtoChunk result = original.call(level, poi, info, pos, copy);
        result.setUnsaved(true);
        return result;
    }
}
