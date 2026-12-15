package io.github.stannummc.stannum.mixin.maid;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.resources.MaidChessGeometry;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.github.tartaricacid.touhoulittlemaid.client.model.CChessPiecesModel", remap = false)
abstract class MaidChessGeometryMixin {
    @Unique private float[] stannum$pieceGeometry;

    @Redirect(method = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/github/tartaricacid/simplebedrockmodel/client/bedrock/model/BedrockPart;"
                            + "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private void stannum$drawPiece(BedrockPart part, PoseStack pose, VertexConsumer out,
                                   int light, int overlay, float red, float green, float blue, float alpha) {
        float[] geometry = stannum$pieceGeometry;
        if (geometry == null) {
            geometry = MaidChessGeometry.capture(part);
            stannum$pieceGeometry = geometry;
        }
        if (geometry.length == 0) {
            part.render(pose, out, light, overlay, red, green, blue, alpha);
        } else {
            PackedTacZGeometry.render(geometry, pose.m_85850_(), out, light, overlay, red, green, blue, alpha);
        }
    }
}
