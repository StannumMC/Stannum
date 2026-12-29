package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.Iterator;

/** Internal bridge for Powah receiveEnergy. Public/protected cable enumeration is untouched. */
public interface CableViews {
    Iterable<?> stannum$receivingCables();

    static boolean standard(Iterable<?> first, Iterable<?> second) {
        return first != null && second != null && first.getClass() == Rotation.SUBLIST
                && second.getClass() == Rotation.SUBLIST;
    }

    static <T> Iterable<T> once(Iterable<T> first, Iterable<T> second) {
        return new Rotation<>(first, second);
    }

    /** Only the verified single iterator call in receiveEnergy sees this local view. */
    final class Rotation<T> implements Iterator<T>, Iterable<T> {
        private static final Class<?> SUBLIST = new ArrayList<>().subList(0, 0).getClass();

        private final Iterable<T> first;
        private final Iterable<T> second;
        private Iterator<T> current;
        private boolean tail;

        private Rotation(Iterable<T> first, Iterable<T> second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public Iterator<T> iterator() {
            current = first.iterator();
            return this;
        }

        @Override
        public boolean hasNext() {
            if (!tail && !current.hasNext()) {
                current = second.iterator();
                tail = true;
            }
            return current.hasNext();
        }

        @Override
        public T next() {
            return current.next();
        }
    }
}
