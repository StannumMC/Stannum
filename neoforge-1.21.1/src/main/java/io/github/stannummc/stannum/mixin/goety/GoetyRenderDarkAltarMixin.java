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
import net.neoforged.neoforge.items.ItemStackHandler;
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
        BlockPos pos = blockEntity.getBlockPos();
        double dx = (pos.getX() + 0.5D) - cameraPos.x;
        double dz = (pos.getZ() + 0.5D) - cameraPos.z;
        double maxDist = this.getViewDistance();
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
        ItemStackHandler handler = tileEntityIn.itemStackHandler;
        if (handler != null) {
            ItemStack itemStack = handler.getStackInSlot(0);
            if (!itemStack.isEmpty()) {
                Minecraft minecraft = Minecraft.getInstance();
                matrixStackIn.pushPose();
                matrixStackIn.translate(0.5F, 0.85F, 0.5F);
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
        if (tileEntityIn.isShowArea()) {
            matrixStackIn.pushPose();
            matrixStackIn.translate(-0.0005D, -0.0005D, -0.0005D);
            matrixStackIn.scale(0.999F, 0.999F, 0.999F);
            int range = RitualRequirements.range();
            LevelRenderer.renderLineBox(
                    matrixStackIn,
                    bufferIn.getBuffer(RenderType.lines()),
                    new AABB(-range, -range, -range, range + 1, range + 1, range + 1),
                    0.25F,
                    0.25F,
                    1.0F,
                    1.0F);
            matrixStackIn.popPose();
        }
        ci.cancel();
    }
}
