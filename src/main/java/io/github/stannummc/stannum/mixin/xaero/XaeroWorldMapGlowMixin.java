package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroRenderRadarCompat;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.MapWriter;

@Pseudo
@Mixin(value = MapWriter.class, remap = false)
abstract class XaeroWorldMapGlowMixin {
    @Redirect(
            method = "isGlowing(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;m_60791_()I"
            ),
            require = 0
    )
    private int stannum$cachedLightEmission(BlockState state) {
        return XaeroRenderRadarCompat.getCachedLightEmission(state);
    }

    @Inject(
            method = "requestCachedColoursClear()V",
            at = @At("HEAD"),
            require = 0
    )
    private void stannum$clearGlowCache(CallbackInfo ci) {
        XaeroRenderRadarCompat.invalidateGlowCache();
    }
}
