package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.FunctionalBedrockPart;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import io.github.stannummc.stannum.compat.tacz.TacZLeafPoseReuse;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = {BedrockPart.class, FunctionalBedrockPart.class}, remap = false)
abstract class TacZPartPoseMixin {
    @Unique
    private static final String RENDER_9 = "render(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    @Unique
    private static final String RENDER_10 = "render(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;)V";

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85836_()V"))
    private void stannum$pushPartPose(PoseStack poses) {
        if (!TacZLeafPoseReuse.tryPush(poses, (BedrockPart) (Object) this, null)) {
            poses.m_85836_();
        }
    }

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/model/bedrock/BedrockPart;translateAndRotateAndScale(Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void stannum$transformBedrockPart(BedrockPart part, PoseStack poses) {
        TacZLeafPoseReuse.translateAndRotateAndScale(part, poses);
    }

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/model/FunctionalBedrockPart;translateAndRotateAndScale(Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void stannum$transformFunctionalPart(FunctionalBedrockPart part, PoseStack poses) {
        TacZLeafPoseReuse.translateAndRotateAndScale(part, poses);
    }

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/model/bedrock/BedrockPart;compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private void stannum$compilePart(BedrockPart part, PoseStack.Pose pose, VertexConsumer consumer,
                                     int light, int overlay, float red, float green, float blue, float alpha) {
        if ((part instanceof PackedTacZGeometry.SurfaceCompile surface && surface.stannum$requiresSurfaceCompile())
                || !PackedTacZGeometry.tryRenderPartCubes(part.cubes, pose, consumer, light, overlay, red, green, blue, alpha)) {
            part.compile(pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85849_()V"))
    private void stannum$popPartPose(PoseStack poses) {
        TacZLeafPoseReuse.pop(poses);
    }

    @Redirect(method = {RENDER_9, RENDER_10}, require = 0, at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;iterator()Lit/unimi/dsi/fastutil/objects/ObjectListIterator;"))
    private ObjectListIterator<BedrockPart> stannum$childrenIterator(ObjectList<BedrockPart> children) {
        return TacZLeafPoseReuse.childrenIterator(children);
    }
}
