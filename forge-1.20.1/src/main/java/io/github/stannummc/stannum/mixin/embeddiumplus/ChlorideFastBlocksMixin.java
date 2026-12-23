package io.github.stannummc.stannum.mixin.embeddiumplus;

import io.github.stannummc.stannum.compat.embeddium.EmbeddiumPlusCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.srrapero720.chloride.impl.FastBlocks", remap = false)
public abstract class ChlorideFastBlocksMixin {
    @Inject(method = "canUseOnChests()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$fastCanUseOnChests(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(EmbeddiumPlusCompat.canUseOnChestsChloride());
    }
}
