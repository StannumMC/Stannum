package it.hurts.octostudios.octolib.modules.particles.trail;

import com.mojang.blaze3d.vertex.PoseStack;
import it.hurts.octostudios.octolib.modules.particles.RenderProvider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public interface TrailProvider extends RenderProvider<TrailProvider, TrailBuffer> {
    Vec3 getTrailPosition(float partialTicks);

    double getTrailRenderDistance();

    int getTrailUpdateFrequency();

    boolean isTrailAlive();

    boolean isTrailGrowing();

    int getTrailMaxLength();

    int getTrailFadeInColor();

    int getTrailFadeOutColor();

    double getTrailScale();

    int getTrailInterpolationPoints();

    void renderTrail(float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource);

    void draw3dTrail(List<Vec3> points, PoseStack poseStack, MultiBufferSource bufferSource);
}
