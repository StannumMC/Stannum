package io.github.stannummc.stannum.compat;

import net.minecraft.world.level.ChunkPos;
import java.util.HashMap;

/** The index and its chunk references live only as long as the original immutable level snapshot. */
public final class SoundChunkIndex {
    private final long x0, z0;
    private final int width;
    private final Object[] cells;

    private SoundChunkIndex(ChunkPos origin, int radius) {
        x0 = (long) origin.x - radius;
        z0 = (long) origin.z - radius;
        width = 2 * radius;
        cells = new Object[width * width];
    }

    public static SoundChunkIndex build(HashMap<?, ?> map, ChunkPos origin, int radius) {
        if (map == null || map.getClass() != HashMap.class || origin == null || radius < 2 || radius > 16) return null;
        var index = new SoundChunkIndex(origin, radius);
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof ChunkPos key) || key.getClass() != ChunkPos.class) return null;
            int slot = index.slot(key.x, key.z);
            if (slot < 0) return null;
            index.cells[slot] = entry.getValue();
        }
        return index;
    }

    public static Object get(SoundChunkIndex index, HashMap<?, ?> map, int x, int z) {
        if (index == null) return map.get(new ChunkPos(x, z));
        int slot = index.slot(x, z);
        return slot < 0 ? null : index.cells[slot];
    }

    private int slot(int x, int z) {
        long dx = x - x0, dz = z - z0;
        return dx < 0 || dz < 0 || dx >= width || dz >= width ? -1 : (int) (dx * width + dz);
    }
}
