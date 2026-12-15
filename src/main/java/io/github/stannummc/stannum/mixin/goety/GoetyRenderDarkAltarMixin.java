package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.DarkAltarRenderer;
import com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity;
import com.Polarice3.Goety.common.ritual.RitualRequirements;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DarkAltarRenderer.class, remap = false)
public abstract class GoetyRenderDarkAltarMixin implements BlockEntityRenderer<DarkAltarBlockEntity> {
    @Inject(
            method = "shouldRender(Lcom/Polarice3/Goety/common/blocks/entities/DarkAltarBlockEntity;Lnet/minecraft/world/phys/Vec3;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$scalarHorizontalShouldRender(
            DarkAltarBlockEntity blockEntity,
            Vec3 cameraPos,
            CallbackInfoReturnable<Boolean> cir) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        BlockPos pos = blockEntity.m_58899_();
        double dx = (pos.m_123341_() + 0.5D) - cameraPos.f_82479_;
        double dz = (pos.m_123343_() + 0.5D) - cameraPos.f_82481_;
        double maxDist = this.m_142163_();
        cir.setReturnValue(dx * dx + dz * dz < maxDist * maxDist);
    }

    @Inject(
            method = "render(Lcom/Polarice3/Goety/common/blocks/entities/DarkAltarBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$renderWithoutLambdaAllocation(
            DarkAltarBlockEntity tileEntityIn,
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
                matrixStackIn.m_252880_(0.5F, 0.85F, 0.5F);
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
        if (tileEntityIn.isShowArea()) {
            matrixStackIn.m_85836_();
            matrixStackIn.m_85837_(-0.0005D, -0.0005D, -0.0005D);
            matrixStackIn.m_85841_(0.999F, 0.999F, 0.999F);
            int range = RitualRequirements.RANGE;
            LevelRenderer.m_109646_(
                    matrixStackIn,
                    bufferIn.m_6299_(RenderType.m_110504_()),
                    new AABB(-range, -range, -range, range + 1, range + 1, range + 1),
                    0.25F,
                    0.25F,
                    1.0F,
                    1.0F);
            matrixStackIn.m_85849_();
        }
        ci.cancel();
    }
}
