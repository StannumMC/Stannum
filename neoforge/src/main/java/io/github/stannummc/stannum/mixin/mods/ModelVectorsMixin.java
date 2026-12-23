package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.compat.RenderVectors;
import org.joml.Vector3fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = {
        "com.github.alexthe666.citadel.client.model.AdvancedModelBox",
        "com.github.alexthe666.citadel.client.model.basic.BasicModelPart",
        "com.tacz.guns.client.model.bedrock.BedrockCubeBox",
        "com.tacz.guns.client.model.bedrock.BedrockCubePerFace",
        "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox",
        "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart",
        "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer$ModelBox",
        "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer"
}, remap = false)
abstract class ModelVectorsMixin {
    @Redirect(method = {
            "compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            "doRender(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            "render(Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"
    }, at = @At(value = "NEW", target = "(Lorg/joml/Vector3fc;)Lorg/joml/Vector3f;"))
    private Vector3f stannum$normal(Vector3fc source) {
        return RenderVectors.normal(source);
    }

    @Redirect(method = {
            "compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            "doRender(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            "render(Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"
    }, at = @At(value = "NEW", target = "(FFFF)Lorg/joml/Vector4f;"))
    private Vector4f stannum$vertex(float x, float y, float z, float w) {
        return RenderVectors.position(x, y, z, w);
    }
}
