package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.longs.LongArraySet;
import net.minecraft.core.SectionPos;

public final class ContraptionLightGrid {
    private ContraptionLightGrid() {}

    public static LongArraySet build(int x0, int y0, int z0, int x1, int y1, int z1) {
        long nx = (long) x1 - x0 + 1;
        long ny = (long) y1 - y0 + 1;
        long nz = (long) z1 - z0 + 1;
        // Each axis is shorter than the shortest packed section-coordinate period, including at a seam.
        if (nx < 1 || ny < 1 || nz < 1 || nx > 4096 || ny > 4096 || nz > 4096
                || x1 == Integer.MAX_VALUE || y1 == Integer.MAX_VALUE || z1 == Integer.MAX_VALUE) return null;
        long count = nx * ny * nz;
        if (count < 8 || count > 4096) return null;
        long[] data = new long[(int) count];
        int i = 0;
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) data[i++] = SectionPos.m_123209_(x, y, z);
            }
        }
        return new LongArraySet(data);
    }
}
