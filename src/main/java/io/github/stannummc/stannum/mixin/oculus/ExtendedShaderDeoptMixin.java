package io.github.stannummc.stannum.mixin.oculus;

import io.github.stannummc.stannum.compat.oculus.OculusShaderCompat;
import net.irisshaders.iris.gl.blending.BufferBlendOverride;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Snapshots {@code ExtendedShader.bufferBlendOverrides} into a compact array at construction time
 * for {@link io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher#patchExtendedShader}.
 */
@Mixin(value = ExtendedShader.class, remap = false)
abstract class ExtendedShaderDeoptMixin {
    @Shadow @Final private List<BufferBlendOverride> bufferBlendOverrides;

    @Unique
    private BufferBlendOverride[] stannum$overridesArray = OculusShaderCompat.EMPTY_OVERRIDES;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void stannum$snapshotBufferBlendOverrides(CallbackInfo callback) {
        this.stannum$overridesArray = OculusShaderCompat.snapshotOverrides(this.bufferBlendOverrides);
    }
}
