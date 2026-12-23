package com.github.exopandora.shouldersurfing.client.renderer;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.math.Vec2f;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;

public class CrosshairRenderer {
    private static Vec2f computeCrosshairOffset(
            IShoulderSurfing instance,
            Camera camera,
            Matrix4f modelViewMatrix,
            Matrix4f projectionMatrix,
            boolean isDynamic,
            float partialTick
    ) {
        return null;
    }
}
