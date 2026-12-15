package it.hurts.octostudios.octolib.modules.particles;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

public interface RenderProvider<P extends RenderProvider<P, B>, B extends RenderBuffer<P, B>> {
    Vec3 getRenderPosition(float partialTicks);

    void render(float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource);

    double getRenderDistance();

    boolean shouldRender(B buffer);

    int getUpdateFrequency();

    B createBuffer();
}
