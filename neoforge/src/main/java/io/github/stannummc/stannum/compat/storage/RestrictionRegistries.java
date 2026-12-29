package io.github.stannummc.stannum.compat.storage;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;

import java.util.Optional;

/** Two registry references for one Twilight Forest proximity scan, never registry contents. */
public final class RestrictionRegistries {
    public interface Bridge {}

    private RegistryAccess owner;
    private ResourceKey<?> biomeKey;
    private Registry<?> biomes;
    private ResourceKey<?> rulesKey;
    private Optional<?> rules;

    private static boolean immutable(RegistryAccess access) {
        Class<?> type = access.getClass();
        return type == RegistryAccess.ImmutableRegistryAccess.class
                || type.getSuperclass() == RegistryAccess.ImmutableRegistryAccess.class
                && type.getName().equals("net.minecraft.core.RegistryAccess$1FrozenAccess");
    }

    public static <T> Registry<?> biomes(RegistryAccess access, ResourceKey<? extends Registry<T>> key,
                                          RestrictionRegistries scan) {
        if (scan.owner == access && scan.biomeKey == key && scan.biomes != null) return scan.biomes;
        // A world switch invalidates both references, but never look up the restriction registry
        // until after getKey returns a non-null ID for this biome.
        scan.owner = null;
        scan.biomes = null;
        scan.rules = null;
        Registry<T> value = access.registryOrThrow(key);
        if (value != null && key != null && key.getClass() == ResourceKey.class && immutable(access)) {
            scan.owner = access;
            scan.biomeKey = key;
            scan.biomes = value;
        }
        return value;
    }

    public static <T> Optional<?> restrictions(RegistryAccess access, ResourceKey<? extends Registry<T>> key,
                                                RestrictionRegistries scan) {
        if (scan.owner == access && scan.rulesKey == key && scan.rules != null) return scan.rules;
        Optional<Registry<T>> result = access.registry(key);
        scan.rules = null;
        if (scan.owner == access && key != null && key.getClass() == ResourceKey.class
                && result != null && result.isPresent()) {
            scan.rulesKey = key;
            scan.rules = result;
        }
        return result;
    }
}
