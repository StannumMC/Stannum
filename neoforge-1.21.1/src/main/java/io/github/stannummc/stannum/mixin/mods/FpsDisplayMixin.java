package io.github.stannummc.stannum.mixin.mods;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "me.srrapero720.chloride.impl.Overlay$FPSDisplayBuilder", remap = false)
abstract class FpsDisplayMixin {
    @Shadow private StringBuilder builder;

    // Only the completed string escapes to the overlay. Keep the original flag resets.
    @Redirect(method = "release()V", at = @At(value = "NEW", target = "()Ljava/lang/StringBuilder;"))
    private StringBuilder stannum$reuseBuilder() {
        if (builder == null || builder.capacity() > 1024) return new StringBuilder();
        builder.setLength(0);
        return builder;
    }
}
