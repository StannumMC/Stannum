package io.github.stannummc.stannum.compat;

import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.List;

/** Only the fully merged ModernFix factory is marked. A partial installation still uses the normal copy. */
public interface VerifiedSpawnFactory {
    static <T> ArrayList<T> copy(List<T> view) {
        if (VerifiedSpawnFactory.class.isAssignableFrom(ForgeEventFactory.class)
                && GameplayCollections.standardSpawnList(view)) {
            int n = view.size();
            // Limit the opt-in to short lists. Larger ones regressed in the isolated copy benchmark.
            if (n >= 2 && n <= 8) {
                ArrayList<T> result = new ArrayList<>(n + 1);
                for (int i = 0; i < n; i++) result.add(view.get(i));
                return result;
            }
        }
        return new ArrayList<>(view);
    }
}
