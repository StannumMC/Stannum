package io.github.stannummc.stannum.worldgen;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

public final class ChunkPaletteRemap {
    private static final int CACHE_SIZE = 256;
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private ChunkPaletteRemap() {}

    public static boolean tryRemap(int[] indices, IntUnaryOperator mapIndex) {
        if (indices.length != 4096) {
            return false;
        }

        Scratch scratch = SCRATCH.get();
        if (scratch.inUse) {
            return false;
        }
        scratch.inUse = true;
        try {
            Arrays.fill(scratch.keys, -1);
            int previous = -1;
            int mapped = -1;
            for (int i = 0; i < indices.length; i++) {
                int index = indices[i];
                if (index != previous) {
                    previous = index;
                    if (index < 0) {
                        mapped = mapIndex.applyAsInt(index);
                    } else {
                        int slot = index & (CACHE_SIZE - 1);
                        if (scratch.keys[slot] != index) {
                            scratch.values[slot] = mapIndex.applyAsInt(index);
                            scratch.keys[slot] = index;
                        }
                        mapped = scratch.values[slot];
                    }
                }
                indices[i] = mapped;
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    private static final class Scratch {
        private final int[] keys = new int[CACHE_SIZE];
        private final int[] values = new int[CACHE_SIZE];
        private boolean inUse;
    }
}
