package io.github.stannummc.stannum.compat.superbwarfare;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.item.ItemStack;

/** Mirror the upstream weak identity caches for the last two stacks on each thread. */
public final class GunWrapperCache {
    private static final AtomicLong EPOCH = new AtomicLong();
    private static final ThreadLocal<GunWrapperCache> LOCAL = ThreadLocal.withInitial(GunWrapperCache::new);
    private long generation;
    private WeakReference<GunData> first, second;
    private WeakReference<GunResource> resource, previous;

    private GunWrapperCache() {}

    public static void invalidate() {
        EPOCH.incrementAndGet();
    }

    private static GunWrapperCache current() {
        var cache = LOCAL.get();
        long generation = EPOCH.get();
        if (cache.generation != generation) {
            cache.first = cache.second = null;
            cache.resource = cache.previous = null;
            cache.generation = generation;
        }
        return cache;
    }

    public static GunData lookupGunDataMru(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        var cache = current();
        var data = cache.first == null ? null : cache.first.get();
        if (data != null && data.stack == stack) return data;
        data = cache.second == null ? null : cache.second.get();
        return data != null && data.stack == stack ? data : null;
    }

    public static void storeGunDataMru(ItemStack stack, GunData data) {
        if (data == null || data.stack != stack || stack.isEmpty()) return;
        var cache = LOCAL.get();
        if (cache.generation != EPOCH.get() || cache.first != null && cache.first.refersTo(data)) return;
        cache.second = cache.first;
        cache.first = new WeakReference<>(data);
    }

    public static GunResource lookupGunResourceMru(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        var cache = current();
        var value = cache.resource == null ? null : cache.resource.get();
        if (value != null && value.stack == stack) return value;
        value = cache.previous == null ? null : cache.previous.get();
        return value != null && value.stack == stack ? value : null;
    }

    public static void storeGunResourceMru(ItemStack stack, GunResource value) {
        if (value == null || value.stack != stack || stack.isEmpty()) return;
        var cache = LOCAL.get();
        if (cache.generation != EPOCH.get() || cache.resource != null && cache.resource.refersTo(value)) return;
        cache.previous = cache.resource;
        cache.resource = new WeakReference<>(value);
    }
}
