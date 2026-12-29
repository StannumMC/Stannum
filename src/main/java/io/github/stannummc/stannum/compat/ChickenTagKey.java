package io.github.stannummc.stannum.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.tags.ITagManager;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.lang.ref.WeakReference;

/** One canonical key per tag manager and server resource generation. Membership is always queried live. */
public final class ChickenTagKey {
    private static volatile Entry entry;

    private ChickenTagKey() {}

    public static TagKey<EntityType<?>> get(ITagManager<EntityType<?>> manager, ResourceLocation id) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.m_18695_() || id == null) {
            return manager.createTagKey(id);
        }
        var resources = server.m_177941_();
        if (resources == null) return manager.createTagKey(id);
        var current = entry;
        if (current != null && current.name == id && current.manager.get() == manager
                && current.resources.get() == resources) return current.key;

        var key = manager.createTagKey(id);
        if (key != null && id.getClass() == ResourceLocation.class
                && "iceandfire".equals(id.m_135827_()) && "chickens".equals(id.m_135815_())
                && manager.getClass().getName().equals("net.minecraftforge.registries.ForgeRegistryTagManager")) {
            entry = new Entry(new WeakReference<>(manager), new WeakReference<>(resources), id, key);
        }
        return key;
    }

    private record Entry(WeakReference<?> manager, WeakReference<?> resources,
                         ResourceLocation name, TagKey<EntityType<?>> key) {}
}
