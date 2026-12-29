package io.github.stannummc.stannum.compat;

import net.minecraft.resources.ResourceLocation;

public final class WolfTextureOrder {
    private WolfTextureOrder() {}

    public static boolean matches(ResourceLocation texture) {
        String namespace = texture.getNamespace();
        if (texture.getClass() != ResourceLocation.class || namespace == null || namespace.indexOf(':') >= 0) {
            return texture.toString().startsWith("minecraft:textures/entity/wolf/");
        }
        return "minecraft".equals(namespace) && texture.getPath().startsWith("textures/entity/wolf/");
    }
}
