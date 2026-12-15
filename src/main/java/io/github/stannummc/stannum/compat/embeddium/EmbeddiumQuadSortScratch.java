package io.github.stannummc.stannum.compat.embeddium;

import com.google.common.primitives.Floats;
import io.github.stannummc.stannum.natives.NativeTerrain;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntComparator;

/** Scratch for the non-escaping auxiliary arrays of Embeddium's two merge sorts. */
public final class EmbeddiumQuadSortScratch {
    private static final int INSERTION_SORT_THRESHOLD = 16;
    private static final int MAX_RETAINED_INDICES = 16_384;
    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private EmbeddiumQuadSortScratch() {}

    public static int[] borrow(int[] indices) {
        int count = indices.length;
        if (count < INSERTION_SORT_THRESHOLD || count > MAX_RETAINED_INDICES) return null;
        Workspace workspace = WORKSPACE.get();
        if (workspace.inUse) return null;
        if (workspace.indices == null || workspace.indices.length < count) {
            workspace.indices = new int[count];
        }
        System.arraycopy(indices, 0, workspace.indices, 0, count);
        workspace.inUse = true;
        return workspace.indices;
    }

    public static void release(int[] scratch) {
        if (scratch != null) WORKSPACE.get().inUse = false;
    }

    public static void mergeIndices(int[] indices, IntComparator comparator) {
        int[] scratch = borrow(indices);
        try {
            IntArrays.mergeSort(indices, 0, indices.length, comparator, scratch);
        } finally {
            release(scratch);
        }
    }

    public static void mergeDistances(int[] indices, float[] distances) {
        if (!NativeTerrain.trySortQuads(indices, distances)) {
            mergeIndices(indices, (left, right) -> Floats.compare(distances[right], distances[left]));
        }
    }

    private static final class Workspace {
        private int[] indices;
        private boolean inUse;
    }
}
