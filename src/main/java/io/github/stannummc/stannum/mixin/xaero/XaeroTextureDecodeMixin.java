package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.resources.MemoryImageDecoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

@Pseudo
@Mixin(targets = "xaero.map.MapWriter", remap = false)
abstract class XaeroTextureDecodeMixin {
    @Redirect(method = "loadBlockColourFromTexture(Lnet/minecraft/world/level/block/state/BlockState;Z"
            + "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Registry;Lnet/minecraft/core/BlockPos;)I",
            at = @At(value = "INVOKE", target = "Ljavax/imageio/ImageIO;read(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;"))
    private BufferedImage stannum$decodeMapTexture(InputStream input) throws IOException {
        return MemoryImageDecoder.read(input);
    }
}
