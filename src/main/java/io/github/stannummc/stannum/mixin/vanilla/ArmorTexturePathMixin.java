package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Locale;

@Mixin(value = HumanoidArmorLayer.class, remap = false)
abstract class ArmorTexturePathMixin {
    // Keep Forge's per-piece texture hook and resource lookup, including custom armor overrides.
    @Redirect(method = "getArmorResource(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/entity/EquipmentSlot;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;format(Ljava/util/Locale;Ljava/lang/String;"
                    + "[Ljava/lang/Object;)Ljava/lang/String;"), require = 0)
    private String stannum$formatArmorPath(Locale locale, String pattern, Object[] args) {
        if (locale == Locale.ROOT && args != null) {
            if (args.length == 4 && "%s:textures/models/armor/%s_layer_%d%s.png".equals(pattern)
                    && args[0] instanceof String namespace && args[1] instanceof String material
                    && args[2] instanceof Integer layer && (layer == 1 || layer == 2)
                    && args[3] instanceof String suffix) {
                // Avoid linking a string concatenation call site when armor first enters view.
                return new StringBuilder(64).append(namespace).append(":textures/models/armor/")
                        .append(material).append("_layer_").append(layer.intValue()).append(suffix).append(".png")
                        .toString();
            }
            if (args.length == 1 && "_%s".equals(pattern) && args[0] instanceof String suffix) {
                return "_".concat(suffix);
            }
        }
        return String.format(locale, pattern, args);
    }
}
