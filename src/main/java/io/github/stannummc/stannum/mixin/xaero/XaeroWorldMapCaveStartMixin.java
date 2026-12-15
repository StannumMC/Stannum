package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.misc.CaveStartCalculator;

@Pseudo
@Mixin(value = CaveStartCalculator.class, remap = false)
abstract class XaeroWorldMapCaveStartMixin {
    @Inject(
            method = "getCaving(DDDLnet/minecraft/world/level/Level;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private void stannum$stabilizeCaveRoof(
            double playerX,
            double playerY,
            double playerZ,
            Level world,
            CallbackInfoReturnable<Integer> cir
    ) {
        int rawCaving = cir.getReturnValueI();
        int stabilized = XaeroCaveStabilizer.stabilizeWorldMap(world, playerY, rawCaving);
        if (stabilized != rawCaving) {
            cir.setReturnValue(stabilized);
        }
    }
}
