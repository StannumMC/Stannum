package io.github.stannummc.stannum.compat.storage;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleMaps;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import java.util.ArrayList;

public final class MachineLists {
    private MachineLists() {}

    public static int capacity(int count) {
        // Keep the constructor's exception at the original point, even if demand stays zero.
        if (count < 0) throw new IllegalArgumentException("Illegal Capacity: " + count);
        return count;
    }

    public static <T> ArrayList<T> outputs(ArrayList<T> previous, int capacity) {
        if (previous == null || capacity < 0) return new ArrayList<>(capacity);
        previous.clear();
        previous.ensureCapacity(capacity);
        return previous;
    }

    public static <T> ObjectIterator<Object2DoubleMap.Entry<T>> wires(Object2DoubleMap<T> map) {
        return map.getClass() == Object2DoubleOpenHashMap.class && map.size() >= 4
                ? Object2DoubleMaps.fastIterator(map) : map.object2DoubleEntrySet().iterator();
    }

    /** Stable insertion sort for the private array of exactly eight ascending slot numbers. */
    public static void sortSlots(Integer[] slots, int[] occupied) {
        for (int i = 1; i < slots.length; i++) {
            Integer slot = slots[i];
            int j = i;
            while (j > 0 && occupied[slots[j - 1]] > occupied[slot]) {
                slots[j] = slots[j - 1];
                j--;
            }
            if (j != i) slots[j] = slot;
        }
    }
}
