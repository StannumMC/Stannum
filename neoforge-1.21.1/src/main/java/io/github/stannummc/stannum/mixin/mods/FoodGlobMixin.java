package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.compat.FoodGlobMatcher;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.cazsius.solcarrot.SOLCarrotConfig", remap = false)
abstract class FoodGlobMixin {
    @Inject(method = "matchesAnyPattern", at = @At("HEAD"), cancellable = true)
    private static void stannum$match(String id, Collection<String> patterns, CallbackInfoReturnable<Boolean> cir) {
        if (id != null) cir.setReturnValue(FoodGlobMatcher.matches(id, patterns));
    }
}
