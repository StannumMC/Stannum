package io.github.stannummc.stannum.mixin.iceandfire;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.alexthe666.iceandfire.pathfinding.raycoms.pathjobs.AbstractPathJob", remap = false)
abstract class IceAndFirePathJobDirectionMixin {
    /**
     * Computes the horizontal direction without constructing a temporary offset position.
     */
    @Overwrite(remap = false)
    public static Direction getXZFacing(BlockPos pos, BlockPos neighbor) {
        int dx = neighbor.m_123341_() - pos.m_123341_();
        int dz = neighbor.m_123343_() - pos.m_123343_();
        return Direction.m_122372_((float) dx, 0.0F, (float) dz);
    }
}
