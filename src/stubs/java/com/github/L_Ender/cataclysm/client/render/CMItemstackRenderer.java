package com.github.L_Ender.cataclysm.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class CMItemstackRenderer extends BlockEntityWithoutLevelRenderer {
    public static int ticksExisted;

    public CMItemstackRenderer() {
        super((BlockEntityRenderDispatcher) null, (EntityModelSet) null);
    }

    @Override
    public void m_108829_(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                          MultiBufferSource bufferSource, int light, int overlay) {}
}
