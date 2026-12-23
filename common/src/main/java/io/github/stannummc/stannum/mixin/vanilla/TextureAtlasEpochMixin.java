package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.embeddium.TerrainSpriteActivation;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
abstract class TextureAtlasEpochMixin {
    @Shadow @Final public static ResourceLocation f_118259_;
    @Shadow @Final private ResourceLocation f_118265_;

    @Inject(method = "m_118270_()V", at = @At("RETURN"))
    private void stannum$onCycleAnimationFrames(CallbackInfo ci) {
        if (f_118259_.equals(this.f_118265_)) {
            TerrainSpriteActivation.advanceAtlasEpoch();
        }
    }
}
