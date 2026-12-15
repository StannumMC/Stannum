package com.mega.revelationfix.client.renderer.entity;

import com.Polarice3.Goety.client.render.HellfireRenderer;
import com.Polarice3.Goety.common.entities.projectiles.Hellfire;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public class TheEndHellfireRenderer extends HellfireRenderer {
    public TheEndHellfireRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(Hellfire entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
    }
}
