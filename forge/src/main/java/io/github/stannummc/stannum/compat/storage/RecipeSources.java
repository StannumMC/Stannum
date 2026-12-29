package io.github.stannummc.stannum.compat.storage;

import java.util.List;
import java.util.function.Predicate;

public final class RecipeSources {
    private RecipeSources() {}

    public static <T> boolean allMissing(List<T> sources, Predicate<T> missing) {
        for (int i = 0, size = sources.size(); i < size; i++) {
            if (!missing.test(sources.get(i))) return false;
        }
        return true;
    }
}
