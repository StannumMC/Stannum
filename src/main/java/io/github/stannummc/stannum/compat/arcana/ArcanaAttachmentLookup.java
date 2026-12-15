package io.github.stannummc.stannum.compat.arcana;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ArcanaAttachmentLookup {
    private ArcanaAttachmentLookup() {}

    /** Preserve the first occurrence across the lists returned by Arcana's resource maps. */
    public static Set<?> distinctEntries(Iterable<? extends Iterable<?>> groups) {
        LinkedHashSet<Object> distinct = null;
        for (Iterable<?> group : groups) {
            for (Object id : group) {
                if (distinct == null) {
                    distinct = new LinkedHashSet<>();
                }
                distinct.add(id);
            }
        }
        return distinct == null ? Collections.emptySet() : distinct;
    }
}
