package com.github.L_Ender.lionfishapi.client.model.tools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;

public class AdvancedModelBox extends BasicModelPart {
    public boolean scaleChildren;
    public ObjectList<LionfishModelRenderUtils.ModelBox> cubeList = new ObjectArrayList<>();
    public ObjectList<BasicModelPart> childModels = new ObjectArrayList<>();
    public float offsetX;
    public float offsetY;
    public float offsetZ;

    public AdvancedModelBox(AdvancedEntityModel<?> model, String name) {
        super(model);
    }

    public AdvancedModelBox(AdvancedEntityModel<?> model) {
        super(model);
    }

    @Override
    public void translateAndRotate(PoseStack poseStack) {}

    @Override
    public void render(PoseStack poseStack, VertexConsumer consumer,
                       int light, int overlay,
                       float red, float green, float blue, float alpha) {}
}
