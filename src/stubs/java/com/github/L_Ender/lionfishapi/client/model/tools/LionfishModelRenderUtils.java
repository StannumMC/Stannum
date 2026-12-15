package com.github.L_Ender.lionfishapi.client.model.tools;

public class LionfishModelRenderUtils {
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
