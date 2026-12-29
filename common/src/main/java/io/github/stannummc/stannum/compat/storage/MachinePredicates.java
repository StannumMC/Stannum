package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class MachinePredicates {
    private MachinePredicates() {}

    public static <T, R> List<R> capture(List<T> boxes, Function<T, List<R>> query) {
        List<R> result = new ArrayList<>();
        for (T box : boxes) {
            List<R> items = query.apply(box);
            if (items.getClass() == ArrayList.class) {
                for (int i = 0; i < items.size(); i++) result.add(items.get(i));
            } else {
                // Preserve the original stream traversal and close semantics for custom results.
                try (var stream = items.stream()) {
                    if (stream != null) stream.sequential().forEachOrdered(result::add);
                }
            }
        }
        return result;
    }

    public static boolean knownMachine(Object machine) {
        return switch (machine.getClass().getName()) {
            case "com.buuz135.industrial.block.core.tile.LatexProcessingUnitTile",
                 "com.buuz135.industrial.block.agriculturehusbandry.tile.MobCrusherTile" -> true;
            default -> false;
        };
    }

    public static <T> boolean installed(List<T> snapshot, Predicate<T> augment, Predicate<T> matches) {
        if (snapshot.getClass() != ArrayList.class) {
            return snapshot.stream().filter(augment).filter(matches).collect(Collectors.toList()).size() > 0;
        }
        return first(snapshot, augment, matches).present;
    }

    public static <T> List<T> firstMob(List<T> entities, Predicate<T> eligible, Predicate<T> alive) {
        if (entities.getClass() != ArrayList.class) {
            return entities.stream().filter(eligible).filter(alive).collect(Collectors.toList());
        }
        First<T> first = first(entities, eligible, alive);
        return first.present ? Collections.singletonList(first.value) : Collections.emptyList();
    }

    private static final class First<T> {
        T value;
        boolean present;
    }

    private static <T> First<T> first(List<T> source, Predicate<T> eligible, Predicate<T> matches) {
        // Stream.collect traverses the source spliterator to the end. Keep its modification
        // check at the same point even when a callback mutates the source.
        First<T> first = new First<>();
        source.spliterator().forEachRemaining(value -> {
            if (eligible.test(value) && matches.test(value) && !first.present) {
                first.value = value;
                first.present = true;
            }
        });
        return first;
    }
}
