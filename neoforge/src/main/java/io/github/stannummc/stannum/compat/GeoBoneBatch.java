package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.renderer.GeoRenderer;

public interface GeoBoneBatch {
    boolean stannum$draw(PoseStack poses, VertexConsumer consumer, int light, int overlay, int color);

    // A renderer that overrides either hook must see all of its original calls.
    ClassValue<Boolean> STANDARD = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("renderCube", PoseStack.class, GeoCube.class, VertexConsumer.class,
                        int.class, int.class, int.class).getDeclaringClass() == GeoRenderer.class
                        && type.getMethod("createVerticesOfQuad", GeoQuad.class, Matrix4f.class, Vector3f.class,
                        VertexConsumer.class, int.class, int.class, int.class).getDeclaringClass() == GeoRenderer.class;
            } catch (NoSuchMethodException | SecurityException | LinkageError unavailable) {
                return false;
            }
        }
    };
}
