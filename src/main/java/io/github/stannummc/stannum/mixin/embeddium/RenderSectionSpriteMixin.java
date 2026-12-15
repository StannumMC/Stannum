package io.github.stannummc.stannum.mixin.embeddium;

import io.github.stannummc.stannum.compat.embeddium.RenderSectionSpriteMark;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderSection.class, remap = false)
abstract class RenderSectionSpriteMixin implements RenderSectionSpriteMark {
    @Unique private long stannum$lastAtlasEpoch;

    @Override
    public boolean stannum$claimAtlasEpoch(long epoch) {
        if (stannum$lastAtlasEpoch == epoch) {
            return false;
        }
        stannum$lastAtlasEpoch = epoch;
        return true;
    }

    @Inject(method = "setInfo(Lme/jellysquid/mods/sodium/client/render/chunk/data/BuiltSectionInfo;)V", at = @At("RETURN"))
    private void stannum$resetSpriteEpoch(BuiltSectionInfo info, CallbackInfo ci) {
        stannum$lastAtlasEpoch = 0L;
    }
}
