package io.github.stannummc.stannum.compat.storage;

import java.util.function.Function;
import java.util.function.Supplier;

/** A new supplier per slot. Both consumers see the same lazy copy; exceptions leave it retryable. */
public final class SlotCopy<T> implements Supplier<T> {
    private final Function<T, T> copy;
    private T value;
    private volatile boolean initialized;

    private SlotCopy(T source, Function<T, T> copy) {
        this.copy = copy;
        value = source;
    }

    public static <T> Supplier<T> of(T source, Function<T, T> copy) {
        return new SlotCopy<>(source, copy);
    }

    @Override
    public T get() {
        if (!initialized) {
            synchronized (this) {
                if (!initialized) {
                    value = copy.apply(value);
                    initialized = true;
                }
            }
        }
        return value;
    }
}
