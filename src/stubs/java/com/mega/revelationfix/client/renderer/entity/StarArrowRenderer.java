package com.mega.revelationfix.client.renderer.entity;

import com.mega.revelationfix.common.entity.projectile.StarArrow;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public class StarArrowRenderer extends EntityRenderer<StarArrow> {
    public StarArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public void render(StarArrow entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
    }

    @Override
    public ResourceLocation m_5478_(StarArrow entity) {
        return null;
    }
}
