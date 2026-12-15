package io.github.stannummc.stannum.mixin.revelationfix;

import mezz.jei.api.registration.IRecipeCategoryRegistration;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.mega.revelationfix.common.compat.jei.JeiPlugin", remap = false)
abstract class RevelationFixJeiTetraMixin {
    @Inject(method = "registerCategories(Lmezz/jei/api/registration/IRecipeCategoryRegistration;)V",
            at = @At(value = "FIELD", opcode = Opcodes.PUTSTATIC, shift = At.Shift.AFTER,
                    target = "Lcom/mega/revelationfix/common/compat/jei/JeiPlugin;HAMMER_ICON:"
                            + "Lmezz/jei/api/gui/drawable/IDrawableStatic;"), cancellable = true)
    private void stannum$skipTetraCategories(IRecipeCategoryRegistration registration, CallbackInfo callback) {
        callback.cancel();
    }
}
