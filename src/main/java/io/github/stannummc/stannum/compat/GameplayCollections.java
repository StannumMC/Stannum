package io.github.stannummc.stannum.compat;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import net.minecraft.world.entity.EntityType;

import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public final class GameplayCollections {
    private GameplayCollections() {}

    public static <T> Optional<T> first(Collection<T> values, Predicate<? super T> test) {
        for (T value : values) if (test.test(value)) return Optional.of(value);
        return Optional.empty();
    }

    public static <T> Iterator<T> quadIterator(List<T> quads) {
        return quads == List.of() ? Collections.emptyIterator() : quads.iterator();
    }

    private static final class Guava {
        private static final Class<?> REGULAR = ImmutableList.of(1, 2).getClass();
        private static final boolean KNOWN = REGULAR.getName().equals("com.google.common.collect.RegularImmutableList");
    }

    private static final class Slots {
        private static final Class<?> TABLE = ImmutableMap.of(1, 1, 2, 2).getClass();
    }

    public static boolean standardSlots(Map<?, ?> slots, Object key) {
        return slots != null && slots.getClass() == Slots.TABLE
                && key != null && key.getClass() == EntityType.class;
    }

    public static boolean standardSpawnList(List<?> spawns) {
        return spawns != null && Guava.KNOWN && spawns.getClass() == Guava.REGULAR;
    }

    public static <T> boolean hasSpawn(List<T> spawns, Predicate<? super T> predicate) {
        for (int i = 0, n = spawns.size(); i < n; i++) {
            if (predicate.test(spawns.get(i))) return true;
        }
        return false;
    }
}
