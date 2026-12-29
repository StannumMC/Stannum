package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.List;

public interface BeeTimer {
    long stannum$ticksRemaining();

    static boolean allWaiting(List<?> residents) {
        if (residents == null || residents.getClass() != ArrayList.class) return false;
        int size = residents.size();
        for (int i = 0; i < size; i++) {
            Object value = residents.get(i);
            // The same BeeData may occur more than once. Even if all entries alias it, no tick
            // may cross the old-value threshold. Reject missing instrumentation and subclasses.
            if (!(value instanceof BeeTimer timer)
                    || !value.getClass().getName().equals("net.minecraft.world.level.block.entity.BeehiveBlockEntity$BeeData")
                    || timer.stannum$ticksRemaining() < size - 1L) return false;
        }
        return true;
    }
}
