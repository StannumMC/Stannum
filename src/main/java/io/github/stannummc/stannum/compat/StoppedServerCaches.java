package io.github.stannummc.stannum.compat;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public final class StoppedServerCaches {
    // One registration per verified class initializer. Never keep a replaced map alive.
    private static final CopyOnWriteArrayList<WeakReference<Map<?, ?>>> CACHES = new CopyOnWriteArrayList<>();

    private StoppedServerCaches() {}

    public static void track(Map<?, ?> cache) {
        if (cache != null && cache.getClass() == HashMap.class) CACHES.add(new WeakReference<>(cache));
    }

    public static void onStopped(ServerStoppedEvent event) {
        MinecraftServer stopped = event.getServer();
        // Forge posts this on the server thread after all dimensions have saved and closed.
        // AMWorldData can store the calling dimension even when it reads overworld data.
        for (var ref : CACHES) {
            var cache = ref.get();
            if (cache != null) {
                cache.keySet().removeIf(key -> key == stopped
                        || key instanceof ServerLevel level && level.m_7654_() == stopped);
            }
        }
    }
}
