package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Consumer;

public final class TickerRemovals {
    private TickerRemovals() {}

    private static final ClassValue<Boolean> IDENTITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (!type.getName().startsWith("einstein.subtle_effects.ticking.")) return false;
            try {
                return type.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
            } catch (NoSuchMethodException | SecurityException | NoClassDefFoundError unavailable) {
                return false;
            }
        }
    };

    public static <T> void remove(List<T> queue, Consumer<T> original, List<T> active) {
        if (active == queue || active.getClass() != ArrayList.class || queue.getClass() != ArrayList.class
                || queue.size() < 8 || active.size() < 32) {
            queue.forEach(original);
            return;
        }
        // ArrayList.remove compares the queued object to each candidate. Unknown equality must run upstream.
        for (T ticker : queue) {
            if (ticker == null || !IDENTITY.get(ticker.getClass())) {
                queue.forEach(original);
                return;
            }
        }
        var counts = new IdentityHashMap<T, Integer>(queue.size());
        for (T ticker : queue) counts.merge(ticker, 1, Integer::sum);
        active.removeIf(ticker -> {
            Integer count = counts.get(ticker);
            if (count == null) return false;
            if (count == 1) counts.remove(ticker);
            else counts.put(ticker, count - 1);
            return true;
        });
    }
}
