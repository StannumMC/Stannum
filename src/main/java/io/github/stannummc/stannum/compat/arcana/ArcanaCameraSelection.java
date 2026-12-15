package io.github.stannummc.stannum.compat.arcana;

import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

public final class ArcanaCameraSelection {
    private ArcanaCameraSelection() {}

    public static <T> T firstMinimum(ArrayList<T> cameras, Predicate<? super T> eligible,
                                      ToLongFunction<? super T> deadline) {
        T selected = null;
        for (int index = 0, size = cameras.size(); index < size; index++) {
            T candidate = cameras.get(index);
            if (eligible.test(candidate)
                    && (selected == null || deadline.applyAsLong(selected) > deadline.applyAsLong(candidate))) {
                selected = candidate;
            }
        }
        return selected;
    }
}
