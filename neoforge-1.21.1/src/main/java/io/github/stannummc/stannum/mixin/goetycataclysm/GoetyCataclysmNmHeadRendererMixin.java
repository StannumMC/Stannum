package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.client.render.block.NMHeadBlockEntityRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.SkullModelBase;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches {@code NMHeadModel} on the render thread for {@code Goety_Cataclysm 1.9.3+}'s
 * {@link NMHeadBlockEntityRenderer}, eliminating per-frame {@code bakeLayer} and EMF wrapping.
 * Auto-skipped on {@code 1.6.4} via {@code BytecodeProbe}.
 */
@Pseudo
@Mixin(value = NMHeadBlockEntityRenderer.class, remap = false)
public abstract class GoetyCataclysmNmHeadRendererMixin {

    @Shadow(remap = false)
    @Final
    private static ResourceLocation ORIGINAL;

    @Inject(
            method = "renderSkull(Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$renderCachedNmSkull(
            Direction direction, float yRot, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getEntityModels() == null) {
            return;
        }
        SkullModelBase skullModel = GoetyCataclysmCompat.getOrBakeNmHeadModel(mc.getEntityModels());
        if (skullModel == null) {
            return;
        }
        poseStack.pushPose();
        if (direction == null) {
            poseStack.translate(0.5D, 0.0D, 0.5D);
        } else {
            float f = 0.25F;
            poseStack.translate(0.5F - (float) direction.getStepX() * f, f, 0.5F - (float) direction.getStepZ() * f);
        }
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCullZOffset(ORIGINAL));
        skullModel.setupAnim(0.0F, yRot, 0.0F);
        skullModel.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, -1);
        poseStack.popPose();
        ci.cancel();
    }

    @Inject(
            method = "renderItemSkull(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$renderCachedNmItemSkull(
            ItemStack stack, Direction direction, float yRot, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getEntityModels() == null) {
            return;
        }
        SkullModelBase skullModel = GoetyCataclysmCompat.getOrBakeNmHeadModel(mc.getEntityModels());
        if (skullModel == null) {
            return;
        }
        poseStack.pushPose();
        if (direction == null) {
            poseStack.translate(0.5D, 0.0D, 0.5D);
        } else {
            float f = 0.25F;
            poseStack.translate(0.5F - (float) direction.getStepX() * f, f, 0.5F - (float) direction.getStepZ() * f);
        }
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.scale(0.25F, 0.25F, 0.25F);
        VertexConsumer consumer = ItemRenderer.getFoilBufferDirect(
                bufferSource, RenderType.entityTranslucent(ORIGINAL), true, stack.hasFoil());
        skullModel.setupAnim(0.0F, yRot, 0.0F);
        skullModel.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, -1);
        poseStack.popPose();
        ci.cancel();
    }
}
