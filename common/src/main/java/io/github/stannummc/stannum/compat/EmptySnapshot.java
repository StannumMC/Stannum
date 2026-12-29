package io.github.stannummc.stannum.compat;

import java.util.HashMap;
import java.util.Map;

/** Implemented only by handlers with a verified, unmodified snapshot getter. */
public interface EmptySnapshot {
    Map<?, ?> stannum$snapshotSource();

    static boolean canSkip(Object target, Class<?> expected) {
        if (!(target instanceof EmptySnapshot access) || target.getClass() != expected) return false;
        var map = access.stannum$snapshotSource();
        return map != null && map.getClass() == HashMap.class && map.values().isEmpty();
    }
}
