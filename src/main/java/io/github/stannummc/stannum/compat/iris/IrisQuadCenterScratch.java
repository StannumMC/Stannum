package io.github.stannummc.stannum.compat.iris;

import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Vector3f;

import java.util.Arrays;

/** Scratch owned by one Iris segment buffer. Saved sort states receive their own values. */
public final class IrisQuadCenterScratch {
    public static final int MAX_CENTERS = 1024;
    private static final VertexSorting DISTANCE = knownSorter(VertexSorting.f_276450_);
    private static final VertexSorting ORTHOGRAPHIC = knownSorter(VertexSorting.f_276633_);
    private Vector3f[] storage = new Vector3f[0];
    private Vector3f[] current;

    public static boolean builtIn(VertexSorting sorting) {
        return sorting != null && (sorting == DISTANCE || sorting == ORTHOGRAPHIC);
    }

    private static VertexSorting knownSorter(VertexSorting sorting) {
        if (sorting == null) return null;
        Class<?> type = sorting.getClass();
        if ((type.isHidden() && type.getNestHost() == VertexSorting.class)
                || type.getName().equals("me.jellysquid.mods.sodium.client.util.sorting.VertexSorters$SortByDistance")) {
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

    public boolean owns(Vector3f[] centers) {
        return centers != null && centers == current;
    }

    public Vector3f[] detach(Vector3f[] centers) {
        if (!owns(centers)) return centers;
        Vector3f[] saved = new Vector3f[centers.length];
        for (int i = 0; i < saved.length; i++) saved[i] = new Vector3f(centers[i]);
        return saved;
    }

    public static void store(Vector3f[] centers, int index, float x, float y, float z) {
        Vector3f point = centers[index];
        if (point == null) centers[index] = new Vector3f(x, y, z);
        else point.set(x, y, z);
    }
}
