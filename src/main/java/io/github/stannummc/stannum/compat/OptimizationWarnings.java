package io.github.stannummc.stannum.compat;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/** Records the first failure per optimization without retaining exceptions or game objects. */
public final class OptimizationWarnings {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/Compatibility");
    private static volatile List<Notice> notices = List.of();

    public record Notice(String optimization, String errorType) {}

    private OptimizationWarnings() {}

    public static void fallback(String optimization, String target, Throwable failure) {
        synchronized (OptimizationWarnings.class) {
            for (Notice notice : notices) {
                if (notice.optimization().equals(optimization)) {
                    return;
                }
            }
            var updated = new ArrayList<>(notices);
            updated.add(new Notice(optimization, failure.getClass().getSimpleName()));
            notices = List.copyOf(updated);
        }
        LOGGER.warn("Optimization {} fell back to original behavior for {}", optimization, target, failure);
    }

    public static List<Notice> snapshot() {
        return notices;
    }
}
