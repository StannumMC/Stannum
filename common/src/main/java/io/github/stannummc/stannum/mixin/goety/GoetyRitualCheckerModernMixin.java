package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.ritual.RitualChecker;
import io.github.stannummc.stannum.compat.goety.common.GoetyRitualStructureCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = RitualChecker.class, remap = false)
public abstract class GoetyRitualCheckerModernMixin {

    @Inject(method = "checkBlocks(Z)Z", at = @At("HEAD"), cancellable = true)
    private void stannum$fastCheckBlocksModern(boolean blockEntity, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(GoetyRitualStructureCache.checkBlocksModernFast((RitualChecker) (Object) this, blockEntity));
    }
}
