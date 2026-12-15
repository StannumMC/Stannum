package io.github.stannummc.stannum.mixin.oculus;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.gl.uniform.Uniform;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Provides the combined tick/frame gate invoked by
 * {@link io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher#patchProgramUniforms} to prevent
 * HotSpot C2 {@code unstable_if/none} deoptimization loops on the 20 Hz {@code lastTick != currentTick} branch.
 */
@Mixin(value = ProgramUniforms.class, remap = false)
abstract class ProgramUniformsDeoptMixin {
    @Shadow @Final private ImmutableList<Uniform> perTick;
    @Shadow @Final private ImmutableList<Uniform> perFrame;
    @Shadow long lastTick;
    @Shadow int lastFrame;

    @Shadow
    private void updateStage(ImmutableList<Uniform> uniforms) {}

    @Unique
    private void stannum$updateTickAndFrame(long currentTick, int currentFrame) {
        // Combine frame (every frame) and tick (20 Hz) into one hot branch so C2 never emits
        // an unstable_if uncommon trap on the low-frequency tick check in the draw hot path.
        if ((((long) (this.lastFrame ^ currentFrame)) | (this.lastTick ^ currentTick)) != 0L) {
            this.stannum$applyTickOrFrame(currentTick, currentFrame);
        }
    }

    @Unique
    private void stannum$applyTickOrFrame(long currentTick, int currentFrame) {
        if (this.lastTick != currentTick) {
            this.lastTick = currentTick;
            this.updateStage(this.perTick);
        }
        if (this.lastFrame != currentFrame) {
            this.lastFrame = currentFrame;
            this.updateStage(this.perFrame);
        }
    }
}
