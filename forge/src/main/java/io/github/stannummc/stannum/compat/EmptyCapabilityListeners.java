package io.github.stannummc.stannum.compat;

import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;

public final class EmptyCapabilityListeners {
    public static final boolean CACHE_PROVIDERS = Boolean.parseBoolean(
            System.getProperty("stannum.cacheCapabilityProviders", "true"));
    private static final boolean REUSE_LOCKS = Boolean.parseBoolean(
            System.getProperty("stannum.capabilityLockReuse", "false"));
    private static final HashSet<?> EMPTY = new HashSet<>(0) {
        @Override
        public boolean add(Object o) {
            return false;
        }
    };
    private static final Object[] LOCKS = REUSE_LOCKS ? createLockStripes() : null;
    private static final AtomicInteger NEXT = new AtomicInteger();

    private static Object[] createLockStripes() {
        Object[] locks = new Object[64];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    private EmptyCapabilityListeners() {}

    public static HashSet<?> shared() {
        return EMPTY;
    }

    public static Object nextLock() {
        return LOCKS != null ? LOCKS[NEXT.getAndIncrement() & 63] : new Object();
    }
}
