package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;

import java.util.Set;

public final class SimulationGrid {
    private SimulationGrid() {}

    /** Only the temporary lookup may use a mutable coordinate. No caller may insert it or pass it to a world. */
    public static boolean visited(Set<BlockPos> seen, BlockPos.MutableBlockPos key, BlockPos origin, BlockPos offset) {
        if (key == null || origin == null || offset == null
                || origin.getClass() != BlockPos.class || offset.getClass() != BlockPos.class) return false;
        key.m_122178_(origin.m_123341_() + offset.m_123341_(), origin.m_123342_() + offset.m_123342_(),
                origin.m_123343_() + offset.m_123343_());
        return seen.contains(key);
    }

    public static BlockPos.MutableBlockPos cursor(BlockPos seed, int max, boolean plants) {
        if (seed == null || seed.getClass() != BlockPos.class || max < 2 || max > (plants ? 16 : 31)) return null;
        return new BlockPos.MutableBlockPos();
    }

    /** The table's one-cell padding and the eight distinct Moore neighbors are both required. */
    public static boolean standardGrid(int[][] table, int diameter, int[][] neighbors) {
        if (diameter < 1 || diameter > 25 || (diameter & 1) == 0 || table == null || table.length != diameter + 2
                || neighbors == null || neighbors.length != 8) return false;
        for (var row : table) if (row == null || row.length != table.length) return false;
        int mask = 0;
        for (var step : neighbors) {
            if (step == null || step.length != 2 || step[0] < -1 || step[0] > 1 || step[1] < -1 || step[1] > 1) return false;
            mask |= 1 << ((step[0] + 1) * 3 + step[1] + 1);
        }
        return mask == 0x1ef;
    }

    public static int column(int[][] table, int x, int z) {
        return (table[x][z] >= 0 ? 1 : 0) + (table[x + 1][z] >= 0 ? 1 : 0) + (table[x + 2][z] >= 0 ? 1 : 0);
    }
}
