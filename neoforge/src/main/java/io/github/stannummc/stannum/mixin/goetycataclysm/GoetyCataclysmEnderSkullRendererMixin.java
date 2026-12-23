package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.Goety.client.render.model.RedstoneGolemSkullModel;
import com.Polarice3.goety_cataclysm.client.render.block.EnderGolemSkullBlockEntityRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.goety.addons.GoetyCataclysmCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches {@link RedstoneGolemSkullModel} on the render thread keyed by {@code EntityModelSet}
 * and its internal roots map, eliminating per-frame {@code bakeLayer} and EMF model wrapping in
 * {@link EnderGolemSkullBlockEntityRenderer}.
 */
@Mixin(value = EnderGolemSkullBlockEntityRenderer.class, remap = false)
public abstract class GoetyCataclysmEnderSkullRendererMixin {

    @Shadow(remap = false)
    @Final
    protected static ResourceLocation TEXTURE;

    @Inject(
            method = "renderSkull(Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$renderCachedSkull(
            Direction direction, float yRot, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getEntityModels() == null) {
            return;
        }
        RedstoneGolemSkullModel skullModel = GoetyCataclysmCompat.getOrBakeEnderSkullModel(mc.getEntityModels());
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
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCullZOffset(TEXTURE));
        skullModel.setupAnim(0.0F, yRot, 0.0F);
        skullModel.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, -1);
        poseStack.popPose();
        ci.cancel();
    }

    @Inject(
            method = "renderItemSkull(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$renderCachedItemSkull(
            ItemStack stack, Direction direction, float yRot, PoseStack poseStack,
            MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getEntityModels() == null) {
            return;
        }
        RedstoneGolemSkullModel skullModel = GoetyCataclysmCompat.getOrBakeEnderSkullModel(mc.getEntityModels());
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
        poseStack.scale(0.5F, 0.5F, 0.5F);
        VertexConsumer consumer = ItemRenderer.getFoilBufferDirect(
                bufferSource, RenderType.entityTranslucent(TEXTURE), true, stack.hasFoil());
        skullModel.setupAnim(0.0F, yRot, 0.0F);
        skullModel.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, -1);
        poseStack.popPose();
        ci.cancel();
    }
}
