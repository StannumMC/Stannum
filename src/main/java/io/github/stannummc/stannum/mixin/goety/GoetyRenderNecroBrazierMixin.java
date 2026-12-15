package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.NecroBrazierRenderer;
import com.Polarice3.Goety.common.blocks.entities.NecroBrazierBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = NecroBrazierRenderer.class, remap = false)
public abstract class GoetyRenderNecroBrazierMixin {
    @Inject(
            method = "render(Lcom/Polarice3/Goety/common/blocks/entities/NecroBrazierBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$skipEmptyBrazierSlots(
            NecroBrazierBlockEntity blockEntity,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int light,
            int overlay,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        Minecraft minecraft = Minecraft.m_91087_();
        poseStack.m_252880_(0.5F, 0.5F, 0.5F);
        Container container = blockEntity.getContainer();
        int size = container.m_6643_();
        Quaternionf sharedRotation = null;
        for (int i = 0; i < size; i++) {
            ItemStack itemStack = container.m_8020_(i);
            if (itemStack.m_41619_()) {
                continue;
            }
            if (sharedRotation == null) {
                float degrees = 3.0F * ((minecraft.f_91073_.m_46467_() % 360L) + partialTicks);
                sharedRotation = GoetyParticleBatcher.arcaCoreRotationDegreesY(degrees);
            }
            poseStack.m_85836_();
            poseStack.m_252781_(sharedRotation);
            minecraft.m_91291_().m_269128_(
                    itemStack,
                    ItemDisplayContext.GROUND,
                    light,
                    overlay,
                    poseStack,
                    buffer,
                    blockEntity.m_58904_(),
                    0);
            poseStack.m_85849_();
        }
        ci.cancel();
    }
}
