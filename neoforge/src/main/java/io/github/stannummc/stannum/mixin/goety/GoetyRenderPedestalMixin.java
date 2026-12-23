package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.PedestalRenderer;
import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PedestalRenderer.class, remap = false)
public abstract class GoetyRenderPedestalMixin {
    @Inject(
            method = "render(Lcom/Polarice3/Goety/common/blocks/entities/PedestalBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderWithoutLambdaAllocation(
            PedestalBlockEntity tileEntityIn,
            float partialTicks,
            PoseStack matrixStackIn,
            MultiBufferSource bufferIn,
            int combinedLightIn,
            int combinedOverlayIn,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        ItemStackHandler handler = tileEntityIn.itemStackHandler;
        if (handler != null) {
            ItemStack itemStack = handler.getStackInSlot(0);
            if (!itemStack.isEmpty()) {
                Minecraft minecraft = Minecraft.getInstance();
                matrixStackIn.pushPose();
                matrixStackIn.translate(0.5F, 1.1F, 0.5F);
                matrixStackIn.scale(1.0F, 1.0F, 1.0F);
                if (minecraft.level != null) {
                    float degrees = 3.0F * ((minecraft.level.getGameTime() % 360L) + partialTicks);
                    matrixStackIn.mulPose(GoetyParticleBatcher.arcaCoreRotationDegreesY(degrees));
                }
                minecraft.getItemRenderer().renderStatic(
                        itemStack,
                        ItemDisplayContext.GROUND,
                        combinedLightIn,
                        combinedOverlayIn,
                        matrixStackIn,
                        bufferIn,
                        tileEntityIn.getLevel(),
                        0);
                matrixStackIn.popPose();
            }
        }
        ci.cancel();
    }
}
