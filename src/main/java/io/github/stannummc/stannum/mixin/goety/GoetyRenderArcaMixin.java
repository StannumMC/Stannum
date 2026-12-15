package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.ArcaRenderer;
import com.Polarice3.Goety.common.blocks.entities.ArcaBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArcaRenderer.class, remap = false)
public abstract class GoetyRenderArcaMixin {
    @Shadow
    @Final
    private static RenderType GLASS_CAGE_RENDER;

    @Shadow
    @Final
    private static RenderType CORE_RENDER;

    @Shadow
    @Final
    private ModelPart cage;

    @Shadow
    @Final
    private ModelPart core;

    @Inject(
            method = "render(Lcom/Polarice3/Goety/common/blocks/entities/ArcaBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderZeroAlloc(
            ArcaBlockEntity blockEntity,
            float partialTicks,
            PoseStack matrixStack,
            MultiBufferSource buffer,
            int combinedLight,
            int combinedOverlay,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        float f = (float) blockEntity.tickCount + partialTicks;
        float f1 = blockEntity.getActiveRotation(partialTicks) * (180.0F / (float) Math.PI);
        float f2 = Mth.m_14031_(f * 0.1F) / 2.0F + 0.5F;
        f2 = f2 * f2 + f2;
        double yOffset = 0.4F + f2 * 0.1F;

        matrixStack.m_85836_();
        matrixStack.m_85837_(0.5D, yOffset, 0.5D);
        matrixStack.m_252781_(GoetyParticleBatcher.arcaCageRotation(f1 * ((float) Math.PI / 180.0F)));
        VertexConsumer cageBuilder = buffer.m_6299_(GLASS_CAGE_RENDER);
        this.cage.m_104301_(matrixStack, cageBuilder, combinedLight, combinedOverlay);
        matrixStack.m_85849_();

        matrixStack.m_85836_();
        matrixStack.m_85837_(0.5D, yOffset, 0.5D);
        matrixStack.m_85841_(0.5F, 0.5F, 0.5F);
        matrixStack.m_252781_(GoetyParticleBatcher.arcaCoreRotationDegreesY(3.0F * f));
        VertexConsumer coreBuilder = buffer.m_6299_(CORE_RENDER);
        this.core.m_104301_(matrixStack, coreBuilder, combinedLight, combinedOverlay);
        matrixStack.m_85849_();
        ci.cancel();
    }
}
