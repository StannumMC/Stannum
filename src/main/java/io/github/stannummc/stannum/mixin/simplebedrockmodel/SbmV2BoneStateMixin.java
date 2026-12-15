package io.github.stannummc.stannum.mixin.simplebedrockmodel;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneDefinition;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(value = BoneState.class, remap = false)
public abstract class SbmV2BoneStateMixin {
    @Shadow(remap = false)
    @Final
    private BoneDefinition definition;

    @Shadow(remap = false)
    public float x;

    @Shadow(remap = false)
    public float y;

    @Shadow(remap = false)
    public float z;

    @Shadow(remap = false)
    @Final
    public Quaternionf rotation;

    @Shadow(remap = false)
    public float xScale;

    @Shadow(remap = false)
    public float yScale;

    @Shadow(remap = false)
    public float zScale;

    @Overwrite(remap = false)
    private Matrix4f applyCurrentSelfTransform(Matrix4f matrix) {
        SimpleBedrockModelCompat.applySelfTransform(
                this.definition,
                this.x, this.y, this.z,
                this.rotation,
                this.xScale, this.yScale, this.zScale,
                matrix,
                null);
        return matrix;
    }

    @Overwrite(remap = false)
    private void applyCurrentSelfTransform(Matrix4f matrix, Matrix3f normal) {
        SimpleBedrockModelCompat.applySelfTransform(
                this.definition,
                this.x, this.y, this.z,
                this.rotation,
                this.xScale, this.yScale, this.zScale,
                matrix,
                normal);
    }
}
