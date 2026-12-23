package com.github.mcmodderanchor.simplebedrockmodel.v1.common.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

public interface BedrockCube {
    void compile(PoseStack.Pose pose, Vector3f[] normals, VertexConsumer consumer,
                 int light, int overlay, float r, float g, float b, float a);
}
