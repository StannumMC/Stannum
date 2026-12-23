package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.init.GCGolemTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes {@link GCGolemTypes#addGolems()} idempotent across world loads so {@code GolemType} enum
 * constants are not re-allocated and appended to {@code GolemType.$VALUES} on every dimension load.
 */
@Mixin(value = GCGolemTypes.class, remap = false)
public abstract class GoetyCataclysmGolemTypesMixin {

    @Inject(method = "addGolems()V", at = @At("HEAD"), cancellable = true)
    private static void stannum$skipDuplicateGolemTypeCreation(CallbackInfo ci) {
        if (!GCGolemTypes.NEW_GOLEM_TYPES.isEmpty()) {
            ci.cancel();
        }
    }
}
