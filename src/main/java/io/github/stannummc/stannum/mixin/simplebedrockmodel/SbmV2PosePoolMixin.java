package io.github.stannummc.stannum.mixin.simplebedrockmodel;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = {BakedBedrockModel.class, TreeBedrockModel.class}, remap = false)
public abstract class SbmV2PosePoolMixin {
    @Redirect(
            method = {
                    "renderBone(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;ILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V",
                    "renderBone(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/TreeModelInstance;ILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V"
            },
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85836_()V"),
            remap = false,
            require = 0
    )
    private void stannum$pushPooledPose(PoseStack poseStack) {
        SimpleBedrockModelCompat.pushPosePooled(poseStack);
    }

    @Redirect(
            method = {
                    "renderBone(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;ILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V",
                    "renderBone(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/TreeModelInstance;ILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZZ)V"
            },
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85849_()V"),
            remap = false,
            require = 0
    )
    private void stannum$popPooledPose(PoseStack poseStack) {
        SimpleBedrockModelCompat.popPosePooled(poseStack);
    }
}
