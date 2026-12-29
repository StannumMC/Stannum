package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Checks only standard collections. Never introduce calls to third-party isEmpty implementations. */
public final class StorageCollections {
    private StorageCollections() {}

    public static boolean standardShape(Object shape) {
        return shape != null && switch (shape.getClass().getName()) {
            case "net.minecraft.world.phys.shapes.CubeVoxelShape",
                 "net.minecraft.world.phys.shapes.ArrayVoxelShape" -> true;
            default -> false;
        };
    }

    private static final Class<?> SINGLETON = List.of(1).getClass();
    private static final Class<?> IDENTITY_VALUES = new IdentityHashMap<>().values().getClass();
    private static final Class<?> IDENTITY_SET = Collections.newSetFromMap(new IdentityHashMap<>()).getClass();

    public static Object singleDelegate(List<?> handlers) {
        return handlers != null && handlers.getClass() == SINGLETON && handlers.size() == 1
                ? handlers.get(0) : null;
    }

    private static boolean standard(Stream<?> source) {
        return source.getClass().getModule() == Object.class.getModule()
                && source.getClass().getPackageName().equals("java.util.stream") && !source.isParallel();
    }

    public static <T> Optional<T> firstSlot(Stream<T> source, Predicate<T> hovered, Predicate<T> available) {
        if (!standard(source)) return source.filter(hovered).filter(available).findFirst();
        return source.filter(slot -> hovered.test(slot) && available.test(slot)).findFirst();
    }

    public static <T> Stream<T> present(Stream<Optional<T>> source, Function<Optional<T>, Stream<T>> original) {
        if (standard(source)) {
            return source.mapMulti(Optional::ifPresent);
        }
        return source.flatMap(original);
    }

    public static Iterator<?> snapshot(Collection<?> entries) {
        if (entries.getClass() != IDENTITY_VALUES && entries.getClass() != IDENTITY_SET) {
            return new ArrayList<>(entries).iterator();
        }
        if (entries.isEmpty()) return Collections.emptyIterator();
        // No second copy when ArrayList(Collection) would copy the snapshot it just received.
        return Arrays.asList(entries.toArray()).iterator();
    }

    public static boolean knownEmpty(List<?> values) {
        return values == List.of() || values == Collections.emptyList()
                || (values != null && values.getClass() == ArrayList.class && values.isEmpty());
    }

    public static boolean removeBeltItems(List<?> items, Collection<?> removed) {
        if (items != null && items.getClass() == LinkedList.class
                && removed != null && removed.getClass() == LinkedList.class && removed.isEmpty()) return false;
        return items.removeAll(removed);
    }
}
