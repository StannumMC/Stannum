package io.github.stannummc.stannum.mixin.mods;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "dev.imb11.mru.yacl.ConfigHelper", remap = false)
abstract class ConfigTranslationMixin {
    @Redirect(method = "getText", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String stannum$translationKey(String format, Object[] args) {
        if ("%s.%s.%s.%s".equals(format) && args.length == 4
                && args[0] instanceof String mod && args[1] instanceof String config
                && args[2] instanceof String entry && args[3] instanceof String option) {
            return mod + "." + config + "." + entry + "." + option;
        }
        return String.format(format, args);
    }
}
