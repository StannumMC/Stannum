package io.github.stannummc.stannum.audio;

import net.minecraft.resources.ResourceLocation;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One speculative read across all guns and attachments. Never access TacZ's mutable data map. */
public final class GunSoundWarmup {
    private static final int MAX_SOUNDS = 64;
    private static final int MAX_PER_MAP = 8;
    // TacZ 1.1.7 copies the display into a HashMap. None of its default guns have shoot in the first eight.
    private static final List<String> PRIMARY = List.of("shoot", "draw", "silence", "shoot_3p", "silence_3p");
    private static final AtomicBoolean PENDING = new AtomicBoolean();
    private static volatile Generation active;

    // Only the render thread edits visited. Neither this registry nor a queued job owns the resource pack.
    static final class Generation {
        private final WeakReference<GunSoundCache> cache;
        private final Set<ResourceLocation> visited = new HashSet<>(MAX_SOUNDS);

        Generation(GunSoundCache cache) {
            this.cache = new WeakReference<>(cache);
        }

        boolean current() {
            return this == active;
        }
    }

    private GunSoundWarmup() {}

    public static synchronized void publish(GunSoundCache cache) {
        active = cache == null ? null : new Generation(cache);
    }

    public static synchronized void reset() {
        if (active != null) publish(active.cache.get());
    }

    public static boolean available() {
        return active != null;
    }

    public static boolean warm(Map<String, ?> sounds, Executor executor) {
        Generation ticket = active;
        if (ticket == null || PENDING.get() || sounds == null || sounds.isEmpty()
                || ticket.visited.size() >= MAX_SOUNDS || ticket.cache.get() == null) return false;
        int checked = 0;
        boolean prioritize = sounds.getClass() == HashMap.class;
        if (prioritize) {
            for (String key : PRIMARY) {
                if (!(sounds.get(key) instanceof ResourceLocation id)) continue;
                checked++;
                if (!ticket.visited.contains(id)) return enqueue(ticket, id, executor);
            }
        }
        for (var entry : sounds.entrySet()) {
            if (prioritize && entry.getKey() != null && PRIMARY.contains(entry.getKey())) continue;
            if (!(entry.getValue() instanceof ResourceLocation id)) continue;
            if (++checked > MAX_PER_MAP) break;
            if (!ticket.visited.contains(id)) return enqueue(ticket, id, executor);
        }
        return false;
    }

    private static boolean enqueue(Generation ticket, ResourceLocation id, Executor executor) {
        if (!PENDING.compareAndSet(false, true)) return false;
        try {
            executor.execute(() -> {
                try {
                    GunSoundCache cache = ticket.cache.get();
                    if (cache != null && ticket.current()) cache.prewarm(id, ticket);
                } catch (RuntimeException | LinkageError failure) {
                    System.getLogger("Stannum").log(System.Logger.Level.DEBUG, "Could not prewarm " + id, failure);
                } finally {
                    PENDING.set(false);
                }
            });
            ticket.visited.add(id);
            return true;
        } catch (RejectedExecutionException shutdown) {
            PENDING.set(false);
            return false;
        }
    }
}
