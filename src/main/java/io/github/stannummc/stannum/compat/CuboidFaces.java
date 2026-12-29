package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;

/** Marker methods are present only on the exact Embeddium and pose implementations we inspected. */
public interface CuboidFaces {
    interface PlainPose {}

    int stannum$drawFaces();

    static boolean standard(Object pose, Object matrix, Object view) {
        return pose instanceof PlainPose && pose.getClass() == PoseStack.Pose.class
                && matrix != null && matrix.getClass() == Matrix4f.class
                && view != null && view.getClass() == Matrix4f.class && RenderSystem.isOnRenderThread();
    }
}
