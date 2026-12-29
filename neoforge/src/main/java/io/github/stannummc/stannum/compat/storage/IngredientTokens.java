package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public final class IngredientTokens {
    private IngredientTokens() {}

    private static final String VIEW = "com.google.common.collect.AbstractMapBasedMultimap$RandomAccessWrappedList";
    private static final Class<?> ARRAY = new ArrayList<>().spliterator().getClass();
    private static final List<?> EMPTY = Stream.empty().toList();

    public static <T, R> Collection<?> filtered(Collection<T> values, Predicate<T> belongs, Function<T, R> unwrap) {
        Stream<T> stream;
        if (VIEW.equals(values.getClass().getName())) {
            // Like Collection.stream(), acquire the view's spliterator exactly once. Guava
            // refreshes its mapping at that point. Never probe isEmpty and then refresh again.
            var iterator = values.spliterator();
            if (iterator.getClass() == ARRAY && iterator.getExactSizeIfKnown() == 0) return EMPTY;
            stream = StreamSupport.stream(iterator, false);
        } else {
            stream = values.stream();
        }
        return stream.filter(belongs).map(unwrap).toList();
    }
}
