package io.github.stannummc.stannum.compat.storage;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** The factory's temporary map, only until getSplitCounts receives its two input arrays. */
public final class FactorySlotCounts {
    private int[] slots;
    private int[] counts;
    private int size;
    private Map<Integer, Integer> other;

    public void put(int slot, int count) {
        // 7..12 in ascending order are distinct ascending buckets in a fresh JDK 17/21 HashMap.
        // Reconstruct that same map on a repeated, out-of-order or non-factory key, without
        // repeating a single inventory callback.
        if (other != null) {
            other.put(slot, count);
        } else if (slot < 7 || slot > 12 || (size != 0 && slot <= slots[size - 1])) {
            other = new HashMap<>();
            for (int i = 0; i < size; i++) other.put(slots[i], counts[i]);
            other.put(slot, count);
        } else {
            if (size == 0) {
                slots = new int[6];
                counts = new int[6];
            }
            slots[size] = slot;
            counts[size++] = count;
        }
    }

    public boolean isEmpty() {
        return other == null ? size == 0 : other.isEmpty();
    }

    public int[] slots() {
        if (other != null) {
            slots = new int[other.size()];
            counts = new int[other.size()];
            size = 0;
            for (var entry : other.entrySet()) {
                slots[size] = entry.getKey();
                counts[size++] = entry.getValue();
            }
        }
        return slots.length == size ? slots : Arrays.copyOf(slots, size);
    }

    public int[] counts() {
        return counts.length == size ? counts : Arrays.copyOf(counts, size);
    }
}
