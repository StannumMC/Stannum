package io.github.stannummc.stannum.mixin.oculus;

import io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.ChunkRenderTypeSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Post-apply anchor (priority 1500, running after Mekalus's priority-1000 {@code MixinItemBlockRenderTypes})
 * that elides {@code iris$setCustomRenderType}'s {@code CallbackInfoReturnable} + registry lookup via
 * {@link io.github.stannummc.stannum.compat.oculus.OculusRenderTypePatcher#patchItemBlockRenderTypes}, and invalidates
 * the vanilla block-layer snapshot if {@code setRenderLayer} is called.
 */
@Mixin(value = ItemBlockRenderTypes.class, priority = 1500, remap = false)
abstract class OculusItemBlockRenderTypesMixin {
    @Inject(method = "setRenderLayer(Lnet/minecraft/world/level/block/Block;"
            + "Lnet/minecraftforge/client/ChunkRenderTypeSet;)V", at = @At("RETURN"))
    private static void stannum$invalidateVanillaRenderLayers(Block block,
                                                              ChunkRenderTypeSet renderTypes,
                                                              CallbackInfo callback) {
        OculusRenderTypeCache.invalidateVanillaBlockTypes();
    }
}
