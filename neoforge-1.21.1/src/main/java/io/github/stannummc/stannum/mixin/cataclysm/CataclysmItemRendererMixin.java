package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.client.model.item.Void_Forge_Model;
import com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer;
import com.github.L_Ender.cataclysm.init.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.github.L_Ender.cataclysm.client.render.CMRenderTypes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CMItemstackRenderer.class, remap = false)
public abstract class CataclysmItemRendererMixin {
    @Shadow(remap = false) @Final private static Void_Forge_Model VOID_FORGE_MODEL;
    @Shadow(remap = false) @Final private static ResourceLocation VOID_FORGE_TEXTURE;
    @Shadow(remap = false) @Final private static ResourceLocation VOID_FORGE_LAYER_TEXTURE;

    @Inject(
            method = "renderByItem(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$fastRenderVoidForge(ItemStack stack, ItemDisplayContext context,
                                             PoseStack poseStack, MultiBufferSource bufferSource,
                                             int light, int overlay, CallbackInfo ci) {
        if (!CataclysmCompat.FAST_ITEM_RENDERER_ENABLED || stack == null) {
            return;
        }
        Item item = stack.getItem();
        if (item == null || item != ModItems.VOID_FORGE.get()) {
            return;
        }
        ci.cancel();

        boolean foil = stack.hasFoil();
        poseStack.pushPose();
        try {
            poseStack.translate(0.5F, 0.5F, 0.5F);
            poseStack.scale(1.0F, -1.0F, -1.0F);

            VertexConsumer baseConsumer = ItemRenderer.getArmorFoilBuffer(
                    bufferSource, RenderType.entityCutoutNoCull(VOID_FORGE_TEXTURE), foil);
            VOID_FORGE_MODEL.renderToBuffer(poseStack, baseConsumer, light, overlay);

            VertexConsumer layerConsumer = ItemRenderer.getArmorFoilBuffer(
                    bufferSource, CMRenderTypes.eyes(VOID_FORGE_LAYER_TEXTURE), foil);
            VOID_FORGE_MODEL.renderToBuffer(poseStack, layerConsumer, light, overlay);
        } finally {
            poseStack.popPose();
        }
    }

    @Inject(
            method = "renderByItem(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void stannum$shortCircuitAfterRenderedItem(ItemStack stack, ItemDisplayContext context,
                                                       PoseStack poseStack, MultiBufferSource bufferSource,
                                                       int light, int overlay, CallbackInfo ci) {
        if (CataclysmCompat.FAST_ITEM_RENDERER_ENABLED) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderByItem(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                            value = "INVOKE",
                            target = "Lcom/github/L_Ender/cataclysm/client/render/blockentity/Cataclysm_Skull_Block_Renderer;"
                                    + "renderSkull(Lnet/minecraft/core/Direction;FF"
                                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                                    + "Lnet/minecraft/client/model/SkullModelBase;"
                                    + "Lnet/minecraft/client/renderer/RenderType;"
                                    + "Lnet/minecraft/world/level/block/SkullBlock$Type;Z)V",
                            shift = At.Shift.AFTER
                    ),
            cancellable = true,
            require = 0
    )
    private void stannum$shortCircuitAfterSkull(ItemStack stack, ItemDisplayContext context,
                                                PoseStack poseStack, MultiBufferSource bufferSource,
                                                int light, int overlay, CallbackInfo ci) {
        if (CataclysmCompat.FAST_ITEM_RENDERER_ENABLED) {
            ci.cancel();
        }
    }

}
