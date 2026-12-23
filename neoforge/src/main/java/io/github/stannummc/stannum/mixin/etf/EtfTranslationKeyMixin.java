package io.github.stannummc.stannum.mixin.etf;

import io.github.stannummc.stannum.compat.EmfEtfCacheCompat;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "traben.entity_texture_features.ETFApi", remap = false)
abstract class EtfTranslationKeyMixin {
    @Inject(method = "getBlockEntityTypeToTranslationKey", at = @At("HEAD"), cancellable = true)
    private static void stannum$key(BlockEntityType<?> type, CallbackInfoReturnable<String> result) {
        if (type != null) result.setReturnValue(EmfEtfCacheCompat.cachedBlockEntityTranslationKey(type));
    }
}
