package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.PedestalRenderer;
import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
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
        ItemStackHandler handler = tileEntityIn.itemStackHandler.orElse(null);
        if (handler != null) {
            ItemStack itemStack = handler.getStackInSlot(0);
            if (!itemStack.m_41619_()) {
                Minecraft minecraft = Minecraft.m_91087_();
                matrixStackIn.m_85836_();
                matrixStackIn.m_252880_(0.5F, 1.1F, 0.5F);
                matrixStackIn.m_85841_(1.0F, 1.0F, 1.0F);
                if (minecraft.f_91073_ != null) {
                    float degrees = 3.0F * ((minecraft.f_91073_.m_46467_() % 360L) + partialTicks);
                    matrixStackIn.m_252781_(GoetyParticleBatcher.arcaCoreRotationDegreesY(degrees));
                }
                minecraft.m_91291_().m_269128_(
                        itemStack,
                        ItemDisplayContext.GROUND,
                        combinedLightIn,
                        combinedOverlayIn,
                        matrixStackIn,
                        bufferIn,
                        tileEntityIn.m_58904_(),
                        0);
                matrixStackIn.m_85849_();
            }
        }
        ci.cancel();
    }
}
