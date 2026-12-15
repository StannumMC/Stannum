package com.mega.revelationfix.common.event.handler;

import com.mega.revelationfix.client.renderer.VFRBuilders;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;

public class ClientEventHandler {
    public static VFRBuilders.WorldVFRTrailBuilder normalStarTrailsBuilder;
    public static PoseStack afterParticlePoseStack;

    public static void clientTick(TickEvent.ClientTickEvent event) {
    }

    public static void drawTrails(RenderLevelStageEvent event) {
    }
}
