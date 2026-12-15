package com.mega.revelationfix.client.renderer;

import com.mega.revelationfix.client.renderer.trail.TrailRenderTask;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;

import java.util.Collections;
import java.util.List;

public class VFRBuilders {
    public static class WorldVFRBuilder {
    }

    public static class WorldVFRTrailBuilder extends WorldVFRBuilder {
        public final List<TrailRenderTask> toRender = Collections.emptyList();

        public static WorldVFRTrailBuilder create() {
            return new WorldVFRTrailBuilder();
        }

        public void renderTrails(PoseStack poseStack, LevelRenderer levelRenderer) {
        }
    }
}
