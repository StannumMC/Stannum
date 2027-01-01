package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Locale;

@Mixin(value = HumanoidArmorLayer.class, remap = false)
abstract class ArmorTexturePathMixin {
    @Unique private String[] stannum$armorPaths;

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
                return stannum$armorPath(namespace, material, layer, suffix);
            }
            if (args.length == 1 && "_%s".equals(pattern) && args[0] instanceof String suffix) {
                return "_".concat(suffix);
            }
        }
        return String.format(locale, pattern, args);
    }

    @Unique
    private String stannum$armorPath(String namespace, String material, int layer, String suffix) {
        if (!suffix.isEmpty() && !"_overlay".equals(suffix)) {
            return stannum$buildArmorPath(namespace, material, layer, suffix);
        }

        // Eight slots per layer/suffix. Only keep short input paths, never hook results or resources.
        int group = suffix.isEmpty() ? layer - 1 : layer + 1;
        int hash = material.hashCode();
        int index = group * 8 + ((hash ^ (hash >>> 16)) & 7);
        String[] paths = stannum$armorPaths;
        String path = paths == null ? null : paths[index];
        if (path != null && path.length() - ":textures/models/armor/_layer_1.png".length()
                - suffix.length() - material.length() == namespace.length()
                && path.startsWith(namespace) && path.indexOf(':') == namespace.length()
                && path.startsWith(material, namespace.length() + ":textures/models/armor/".length())) {
            // Preserve the fresh String passed to Forge while sharing its immutable backing array.
            return new String(path);
        }
        path = stannum$buildArmorPath(namespace, material, layer, suffix);
        if (path.length() <= 96 && namespace.indexOf(':') < 0) {
            if (paths == null) stannum$armorPaths = paths = new String[32];
            paths[index] = path;
        }
        return path;
    }

    @Unique
    private static String stannum$buildArmorPath(String namespace, String material, int layer, String suffix) {
        return new StringBuilder(64).append(namespace).append(":textures/models/armor/")
                .append(material).append("_layer_").append(layer).append(suffix).append(".png").toString();
    }
}
