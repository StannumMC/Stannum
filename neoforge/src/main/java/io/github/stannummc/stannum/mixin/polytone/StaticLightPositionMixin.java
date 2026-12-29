package io.github.stannummc.stannum.mixin.polytone;

import io.github.stannummc.stannum.compat.StaticLightPosition;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.mehvahdjukaar.polytone.content.shaders.light.BlockLightSource$LitBlockRecord", remap = false)
abstract class StaticLightPositionMixin implements StaticLightPosition {
    @Shadow @Final private BlockPos pos;

    @Override public boolean stannum$hasFixedPosition() {
        return pos != null && pos.getClass() == BlockPos.class;
    }
}
