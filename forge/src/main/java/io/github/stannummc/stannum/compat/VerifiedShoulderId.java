package io.github.stannummc.stannum.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import java.util.Optional;

/** Installed only on the unmodified Forge identifier parser. Never cache a registry result. */
public interface VerifiedShoulderId {
    final class Empty {
        private static volatile boolean ready;
        private static volatile ResourceLocation id;
        private Empty() {}
    }

    static Optional<EntityType<?>> lookup(String id) {
        if (!"".equals(id) || !VerifiedShoulderId.class.isAssignableFrom(ResourceLocation.class)) {
            return EntityType.m_20632_(id);
        }
        if (!Empty.ready) {
            // The first empty lookup must still trigger EntityType's own initialization.
            var result = EntityType.m_20632_(id);
            Empty.ready = true;
            return result;
        }
        var registry = BuiltInRegistries.f_256780_;
        if (registry == null || !registry.getClass().getName().equals("net.minecraftforge.registries.NamespacedDefaultedWrapper")) {
            return EntityType.m_20632_(id);
        }
        var key = Empty.id;
        if (key == null) {
            key = ResourceLocation.m_135820_(id);
            if (key != null && key.getClass() == ResourceLocation.class
                    && "minecraft".equals(key.m_135827_()) && "".equals(key.m_135815_())) Empty.id = key;
        }
        return registry.m_6612_(key);
    }
}
