package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public final class ClientLookup {
    private static final Object ABSENT = new Object();

    private ClientLookup() {}

    private static final class Camera {
        private static final boolean STANDARD = inherited();
        private static boolean inherited() {
            try {
                return LocalPlayer.class.getMethod("m_20182_").getDeclaringClass() == Entity.class;
            } catch (NoSuchMethodException | SecurityException | LinkageError absent) {
                return false;
            }
        }
    }

    public static boolean stableCamera() {
        return RenderSystem.isOnRenderThread() && Camera.STANDARD;
    }

    public static <T> List<T> nearest(Stream<T> sources, Comparator<T> order) {
        // Match sorted's two phases, with no position reads until filtering has fully returned.
        List<T> candidates = sources.toList();
        if (candidates.size() < 2) return candidates;
        T first = candidates.get(0);
        for (int i = 1; i < candidates.size(); i++) {
            T next = candidates.get(i);
            if (order.compare(next, first) < 0) first = next;
        }
        return List.of(first);
    }

    public static boolean missing(Object value) {
        return value == ABSENT;
    }

    public static Object ability(LinkedHashMap<Object, Object> map, Object key) {
        return map.getOrDefault(key, ABSENT);
    }

    public static Map.Entry<?, ?> abilitySlot(LinkedHashMap<?, ?> abilities, int requested) {
        if (abilities == null || abilities.getClass() != LinkedHashMap.class || !RenderSystem.isOnRenderThread()
                || abilities.size() < 2) return null;
        int index = Mth.m_14045_(requested, 0, abilities.size() - 1);
        var it = abilities.entrySet().iterator();
        while (index-- > 0) it.next();
        return it.next();
    }

    public static boolean standardVariators(Object map, ResourceLocation id) {
        return map != null && map.getClass() == Object2ObjectOpenHashMap.class
                && id != null && id.getClass() == ResourceLocation.class && RenderSystem.isOnRenderThread();
    }

    public static Object variant(Object2ObjectOpenHashMap<Object, Object> map, ResourceLocation id) {
        return map.getOrDefault(id, ABSENT);
    }
}
