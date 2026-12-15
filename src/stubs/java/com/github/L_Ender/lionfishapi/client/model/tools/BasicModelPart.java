package com.github.L_Ender.lionfishapi.client.model.tools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

public class BasicModelPart {
    public float textureWidth = 64.0F;
    public float textureHeight = 32.0F;
    public int textureOffsetX;
    public int textureOffsetY;
    public float rotationPointX;
    public float rotationPointY;
    public float rotationPointZ;
    public float rotateAngleX;
    public float rotateAngleY;
    public float rotateAngleZ;
    public float xScale = 1.0F;
    public float yScale = 1.0F;
    public float zScale = 1.0F;
    public boolean mirror;
    public boolean showModel = true;

    public BasicModelPart(BasicEntityModel<?> model) {}

    public BasicModelPart(int texWidth, int texHeight, int texOffX, int texOffY) {}

    public void translateAndRotate(PoseStack poseStack) {}

    public void render(PoseStack poseStack, VertexConsumer consumer,
                       int light, int overlay,
                       float red, float green, float blue, float alpha) {}

    public static class ModelBox {
        public final float posX1;
        public final float posY1;
        public final float posZ1;
        public final float posX2;
        public final float posY2;
        public final float posZ2;

        public ModelBox(int texOffX, int texOffY,
                        float x, float y, float z,
                        float width, float height, float depth,
                        float deltaX, float deltaY, float deltaZ,
                        boolean mirror, float texWidth, float texHeight) {
            this.posX1 = x;
            this.posY1 = y;
            this.posZ1 = z;
            this.posX2 = x + width;
            this.posY2 = y + height;
            this.posZ2 = z + depth;
        }
    }
}
