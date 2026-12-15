package io.github.stannummc.stannum.mixin.simplebedrockmodel;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneTreeInstance;
import com.maydaymemory.mae.basic.BoneTransform;
import com.maydaymemory.mae.basic.Pose;
import com.maydaymemory.mae.basic.RotationView;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(value = BoneTreeInstance.class, remap = false)
public abstract class SbmV2BoneTreeMixin {
    @Shadow(remap = false)
    @Final
    private BoneState[] bones;

    @Overwrite(remap = false)
    public Matrix4f getGlobalTransform(int index) {
        BoneState[] all = this.bones;
        if (index < 0 || index >= all.length) {
            return new Matrix4f();
        }
        int[] chain = SimpleBedrockModelCompat.borrowAncestorBuffer(all.length);
        int depth = 0;
        int cur = index;
        while (cur >= 0 && cur < all.length && depth < all.length) {
            BoneState bone = all[cur];
            if (bone == null) {
                break;
            }
            chain[depth++] = cur;
            cur = bone.parentIndex();
        }

        Matrix4f result = new Matrix4f();
        for (int i = depth - 1; i >= 0; i--) {
            BoneState bone = all[chain[i]];
            SimpleBedrockModelCompat.applyBoneStateInto(bone, bone.definition(), result, null);
        }
        return result;
    }

    @Overwrite(remap = false)
    public void applyPose(Pose pose) {
        BoneState[] all = this.bones;
        for (BoneTransform bt : pose.getBoneTransforms()) {
            int idx = bt.boneIndex();
            if (idx < 0 || idx >= all.length) {
                continue;
            }
            BoneState bone = all[idx];
            if (bone == null) {
                continue;
            }
            Vector3fc t = bt.translation();
            RotationView r = bt.rotation();
            Vector3fc s = bt.scale();
            bone.x = t.x();
            bone.y = t.y();
            bone.z = t.z();
            bone.rotation.set(r.asQuaternion());
            bone.rotationInEuler.set(r.asEulerAngle());
            bone.xScale = s.x();
            bone.yScale = s.y();
            bone.zScale = s.z();
        }
    }
}
