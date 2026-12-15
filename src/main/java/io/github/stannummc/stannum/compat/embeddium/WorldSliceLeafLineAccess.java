package io.github.stannummc.stannum.compat.embeddium;

/**
 * Direct flat-array leaf-line sampling interface implemented on Embeddium's {@code WorldSlice}
 * (and automatically forwarded by Embeddium's dynamically generated {@code WorldSliceLocal}).
 */
public interface WorldSliceLeafLineAccess {
    boolean stannum$areLeavesAlongLine(int originX, int originY, int originZ,
                                           int stepX, int stepY, int stepZ, int depth);
}
