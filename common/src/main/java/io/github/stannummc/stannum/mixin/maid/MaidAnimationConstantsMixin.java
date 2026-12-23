package io.github.stannummc.stannum.mixin.maid;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.MolangParser;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.value.IValue;
import io.github.stannummc.stannum.resources.MaidAnimationConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = MolangParser.class, remap = false)
abstract class MaidAnimationConstantsMixin {
    @Inject(method = "getConstant(D)Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/IValue;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$reuseDoubleValue(double value, CallbackInfoReturnable<IValue> callback) {
        callback.setReturnValue(MaidAnimationConstants.get(value));
    }
}
