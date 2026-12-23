package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.BrewCauldronRenderer;
import com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = BrewCauldronRenderer.class, remap = false)
public abstract class GoetyRenderBrewCauldronMixin {
    @Redirect(
            method = "render(Lcom/Polarice3/Goety/common/blocks/entities/BrewCauldronBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;m_91104_()Z"
            ),
            remap = false
    )
    private boolean stannum$gateCauldronParticlesTo20Tps(
            Minecraft minecraft,
            BrewCauldronBlockEntity entity,
            float tickDelta,
            PoseStack matrices,
            MultiBufferSource vertexConsumers,
            int light,
            int overlay) {
        if (minecraft.m_91104_()) {
            return true;
        }
        return !GoetyEntityRenderTracker.allowCauldronParticleThisTick(entity);
    }
}
