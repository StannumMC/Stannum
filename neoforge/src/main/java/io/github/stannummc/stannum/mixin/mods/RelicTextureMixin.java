package io.github.stannummc.stannum.mixin.mods;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "it.hurts.sskirillss.relics.utils.FlawlessUtils", remap = false)
abstract class RelicTextureMixin {
    @Redirect(method = "getTexture(ZLnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;replaceFirst(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"))
    private static String stannum$flawless(String name, String pattern, String replacement) {
        if ("\\.png$".equals(pattern) && "_flawless.png".equals(replacement) && name.endsWith(".png")) {
            return name.substring(0, name.length() - 4) + replacement;
        }
        return name.replaceFirst(pattern, replacement);
    }
}
