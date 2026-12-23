package io.github.stannummc.stannum.compat.iris;

import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Vector3f;

import java.util.Arrays;

/** Scratch owned by one Iris segment buffer. Used only while the caller discards the sort state. */
public final class IrisQuadCenterScratch {
    public static final int MAX_CENTERS = 1024;
    private static final VertexSorting DISTANCE = knownSorter(VertexSorting.DISTANCE_TO_ORIGIN);
    private static final VertexSorting ORTHOGRAPHIC = knownSorter(VertexSorting.ORTHOGRAPHIC_Z);
    private Vector3f[] storage = new Vector3f[0];
    private Vector3f[] current;

    public static boolean builtIn(VertexSorting sorting) {
        return sorting != null && (sorting == DISTANCE || sorting == ORTHOGRAPHIC);
    }

    private static VertexSorting knownSorter(VertexSorting sorting) {
        if (sorting == null) return null;
        Class<?> type = sorting.getClass();
        if ((type.isHidden() && type.getNestHost() == VertexSorting.class)
                || type.getName().equals("net.caffeinemc.mods.sodium.client.util.sorting.VertexSorters$SortByDistanceToOrigin")
                || type.getName().equals("net.caffeinemc.mods.sodium.client.util.sorting.VertexSorters$SortByOrthographicZ")) {
            return sorting;
        }
        return null;
    }

    public Vector3f[] acquire(int count) {
        if (current != null && current.length == count) return current;
        if (count > storage.length) {
            int start = storage.length;
            storage = Arrays.copyOf(storage, count);
            for (int i = start; i < count; i++) storage[i] = new Vector3f();
        }
        current = count == storage.length ? storage : Arrays.copyOf(storage, count);
        return current;
    }

}
