package io.github.stannummc.stannum.compat.storage;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.stream.Stream;

public final class ResourceSnapshots {
    private ResourceSnapshots() {}

    private static final Class<?> SNAPSHOT = Stream.empty().toList().getClass();

    public static Collection<?> unique(Collection<?> values) {
        // Larger or custom collections still require real de-duplication. For zero or one
        // element no equals call is possible. Preserve the one original hashCode callback.
        if (values != null && values.getClass() == SNAPSHOT && values.size() <= 1) {
            if (!values.isEmpty()) {
                Object value = ((java.util.List<?>) values).get(0);
                if (value != null) value.hashCode();
            }
            return values;
        }
        return new LinkedHashSet<>(values);
    }
}
