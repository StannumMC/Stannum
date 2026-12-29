package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class AgriculturalQueries {
    private AgriculturalQueries() {}

    public static Set<String> abilities(Map<?, ?> cache, String player) {
        if (cache.getClass() != ConcurrentHashMap.class) {
            return cache.entrySet().stream()
                    .filter(e -> ((Map<?, ?>) e.getValue()).containsKey(player))
                    .map(e -> (String) e.getKey()).collect(Collectors.toSet());
        }
        Set<String> found = new HashSet<>();
        cache.forEach((id, row) -> {
            if (((Map<?, ?>) row).containsKey(player)) found.add((String) id);
        });
        return found;
    }

    public static <T> void grow(Iterable<T> positions, Predicate<T> eligible, Consumer<T> apply) {
        for (T position : positions) {
            if (eligible.test(position)) {
                // Original consumer reads the world again at the same mutable cursor.
                apply.accept(position);
                return;
            }
        }
    }

    public static <T> T firstSlot(List<T> components, Predicate<T> matches) {
        if (components.getClass() != ArrayList.class) {
            return components.stream().filter(matches).findFirst().orElse(null);
        }
        for (int i = 0; i < components.size(); i++) {
            T value = components.get(i);
            if (matches.test(value)) return value;
        }
        return null;
    }
}
