package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;

/** An empty collection is still late-binding until its iterator is first advanced. */
public final class WaypointIterator<T> implements Iterator<T> {
    private final List<T> values;
    private final Predicate<? super T> filter;
    private Iterator<T> delegate;

    private WaypointIterator(List<T> values, Predicate<? super T> filter) {
        this.values = values;
        this.filter = filter;
    }

    public static <T> Iterator<T> sorted(List<T> values, Predicate<? super T> filter) {
        if (values != null && values.getClass() == ArrayList.class && values.isEmpty() && filter != null) {
            return new WaypointIterator<>(values, filter);
        }
        return values.stream().filter(filter).sorted().iterator();
    }

    private Iterator<T> iterator() {
        if (delegate == null) {
            delegate = values.isEmpty() ? List.<T>of().iterator() : values.stream().filter(filter).sorted().iterator();
        }
        return delegate;
    }

    @Override public boolean hasNext() { return iterator().hasNext(); }
    @Override public T next() { return iterator().next(); }
}
