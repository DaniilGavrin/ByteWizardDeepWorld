package ru.bytewizard.deepworld.mixin;

import com.google.gson.JsonElement;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.serialization.Decoder;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import ru.bytewizard.deepworld.dimension.DimensionExtension;

import java.util.Map;
import java.util.Optional;

@Mixin(RegistryDataLoader.class)
public abstract class RegistryDataLoaderMixin {
    // Network registry loading can also read a local known-pack resource.
    // Only alter local world registry construction, never a remote server's definition.
    @Unique
    private static final ThreadLocal<Boolean> deepworld$localLoad = new ThreadLocal<>();

    @WrapMethod(method = "loadContentsFromManager")
    private static <E> void deepworld$localScope(ResourceManager manager,
            RegistryOps.RegistryInfoLookup lookup, WritableRegistry<E> registry, Decoder<E> decoder,
            Map<ResourceKey<?>, Exception> errors, Operation<Void> original) {
        Boolean previous = deepworld$localLoad.get();
        deepworld$localLoad.set(true);
        try {
            original.call(manager, lookup, registry, decoder, errors);
        } finally {
            if (previous == null) deepworld$localLoad.remove();
            else deepworld$localLoad.set(previous);
        }
    }

    @WrapMethod(method = "loadElementFromResource")
    private static <E> void deepworld$extendOverworld(WritableRegistry<E> registry, Decoder<E> decoder,
            RegistryOps<JsonElement> ops, ResourceKey<E> key, Resource resource, RegistrationInfo info,
            Operation<Void> original) {
        if (!Boolean.TRUE.equals(deepworld$localLoad.get()) || !BuiltinDimensionTypes.OVERWORLD.equals(key)) {
            original.call(registry, decoder, ops, key, resource, info);
            return;
        }
        Decoder<E> transformed = decoder.map(RegistryDataLoaderMixin::deepworld$transform);
        // Send the actual dimension definition to clients instead of a vanilla known-pack shortcut.
        original.call(registry, transformed, ops, key, resource, new RegistrationInfo(Optional.empty(), info.lifecycle()));
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static <E> E deepworld$transform(E value) {
        return value instanceof DimensionType type ? (E) DimensionExtension.extend(type) : value;
    }
}
