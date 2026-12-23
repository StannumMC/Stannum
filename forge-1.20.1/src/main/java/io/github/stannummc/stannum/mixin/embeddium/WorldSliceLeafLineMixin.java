package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.embeddium.WorldSliceLeafLineAccess;
import me.jellysquid.mods.sodium.client.world.WorldSlice;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Direct section-stepping leaf-line sampler on Embeddium's {@link WorldSlice}.
 *
 * Because {@code WorldSliceLocalGenerator} copies all interfaces and public instance methods of
 * {@code WorldSlice}, this single-hop method works on both {@code WorldSlice} and {@code WorldSliceLocal},
 * avoiding repeated coordinate origin subtractions, bounds checks, and 2D section-array indexing per step.
 */
@Mixin(value = WorldSlice.class, remap = false)
public abstract class WorldSliceLeafLineMixin implements WorldSliceLeafLineAccess {
    @Shadow @Final private static int SECTION_ARRAY_LENGTH;
    @Shadow @Final private static int BLOCK_ARRAY_LENGTH;
    @Shadow @Final private BlockState[][] blockArrays;
    @Shadow private int originX;
    @Shadow private int originY;
    @Shadow private int originZ;

    @Override
    public boolean stannum$areLeavesAlongLine(int x, int y, int z,
                                              int stepX, int stepY, int stepZ, int depth) {
        if (depth <= 0) {
            return true;
        }
        int max = BLOCK_ARRAY_LENGTH;
        int firstX = x - this.originX + stepX;
        int firstY = y - this.originY + stepY;
        int firstZ = z - this.originZ + stepZ;
        if (firstX < 0 || firstX >= max || firstY < 0 || firstY >= max || firstZ < 0 || firstZ >= max) {
            return false;
        }
        int len = SECTION_ARRAY_LENGTH;
        int secX = firstX >> 4;
        int secY = firstY >> 4;
        int secZ = firstZ >> 4;
        BlockState[][] sections = this.blockArrays;
        BlockState[] section = sections[(secY * len + secZ) * len + secX];
        int idx = ((firstY & 15) << 8) | ((firstZ & 15) << 4) | (firstX & 15);
        BlockState first = section[idx];
        if (first == null || !(first.m_60734_() instanceof LeavesBlock)) {
            return false;
        }
        if (depth == 1) {
            return true;
        }
        int remaining = depth - 1;
        if (remaining >= max && (stepX | stepY | stepZ) != 0) {
            return false;
        }
        int lastX = firstX + stepX * remaining;
        int lastY = firstY + stepY * remaining;
        int lastZ = firstZ + stepZ * remaining;
        if (lastX < 0 || lastX >= max || lastY < 0 || lastY >= max || lastZ < 0 || lastZ >= max) {
            return false;
        }
        // Fast path (~90% of leaf faces): entire ray remains within one 16x16x16 section.
        if (secX == (lastX >> 4) && secY == (lastY >> 4) && secZ == (lastZ >> 4)) {
            int stride = (stepY << 8) + (stepZ << 4) + stepX;
            for (int i = 0; i < remaining; i++) {
                idx += stride;
                BlockState state = section[idx];
                if (state == null || !(state.m_60734_() instanceof LeavesBlock)) {
                    return false;
                }
            }
            return true;
        }
        // Section-boundary crossing path: reload section array only when crossing a 16-block boundary.
        int cx = firstX;
        int cy = firstY;
        int cz = firstZ;
        int curSecX = secX;
        int curSecY = secY;
        int curSecZ = secZ;
        for (int i = 0; i < remaining; i++) {
            cx += stepX;
            cy += stepY;
            cz += stepZ;
            int nextSecX = cx >> 4;
            int nextSecY = cy >> 4;
            int nextSecZ = cz >> 4;
            if (nextSecX != curSecX || nextSecY != curSecY || nextSecZ != curSecZ) {
                curSecX = nextSecX;
                curSecY = nextSecY;
                curSecZ = nextSecZ;
                section = sections[(curSecY * len + curSecZ) * len + curSecX];
            }
            BlockState state = section[((cy & 15) << 8) | ((cz & 15) << 4) | (cx & 15)];
            if (state == null || !(state.m_60734_() instanceof LeavesBlock)) {
                return false;
            }
        }
        return true;
    }
}
