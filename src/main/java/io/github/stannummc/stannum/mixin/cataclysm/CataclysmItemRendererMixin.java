package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.client.model.item.Void_Forge_Model;
import com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer;
import com.github.L_Ender.cataclysm.init.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import io.github.stannummc.stannum.compat.PoseStackPool;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CMItemstackRenderer.class, remap = false)
public abstract class CataclysmItemRendererMixin {
    @Shadow(remap = false) private static Void_Forge_Model VOID_FORGE_MODEL;
    @Shadow(remap = false) private static ResourceLocation VOID_FORGE_TEXTURE;
    @Shadow(remap = false) private static ResourceLocation VOID_FORGE_LAYER_TEXTURE;

    @Unique private static Item stannum$voidForgeItem;

    @Inject(
            method = "m_108829_(Lnet/minecraft/world/item/ItemStack;"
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
        Item item = stack.m_41720_();
        if (item == null || item != stannum$resolveVoidForge()) {
            return;
        }
        ci.cancel();

        boolean foil = stack.m_41790_();
        boolean pooled = PoseStackPool.tryPush(poseStack);
        if (!pooled) {
            poseStack.m_85836_();
        }
        boolean completed = false;
        try {
            poseStack.m_252880_(0.5F, 0.5F, 0.5F);
            poseStack.m_85841_(1.0F, -1.0F, -1.0F);

            VertexConsumer baseConsumer = ItemRenderer.m_115184_(
                    bufferSource, RenderType.m_110458_(VOID_FORGE_TEXTURE), false, foil);
            VOID_FORGE_MODEL.m_7695_(poseStack, baseConsumer, light, overlay, 1.0F, 1.0F, 1.0F, 1.0F);

            VertexConsumer layerConsumer = ItemRenderer.m_115184_(
                    bufferSource, RenderType.m_110488_(VOID_FORGE_LAYER_TEXTURE), false, foil);
            VOID_FORGE_MODEL.m_7695_(poseStack, layerConsumer, light, overlay, 1.0F, 1.0F, 1.0F, 1.0F);
            completed = true;
        } finally {
            if (completed) {
                PoseStackPool.pop(poseStack, pooled);
            } else if (pooled) {
                PoseStackPool.finishDraw();
            }
        }
    }

    @Inject(
            method = "m_108829_(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85849_()V",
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
            method = "m_108829_(Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/item/ItemDisplayContext;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = {
                    @At(
                            value = "INVOKE",
                            target = "Lcom/github/L_Ender/cataclysm/client/render/blockentity/Cataclysm_Skull_Block_Renderer;"
                                    + "renderSkull(Lnet/minecraft/core/Direction;FF"
                                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                                    + "Lcom/github/L_Ender/cataclysm/client/model/block/Cataclysm_Skull_Model_Base;"
                                    + "Lnet/minecraft/client/renderer/RenderType;)V",
                            shift = At.Shift.AFTER
                    ),
                    @At(
                            value = "INVOKE",
                            target = "Lcom/github/L_Ender/cataclysm/client/render/blockentity/Cataclysm_Skull_Block_Renderer;"
                                    + "renderSkull(Lnet/minecraft/core/Direction;FF"
                                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                                    + "Lnet/minecraft/client/model/SkullModelBase;"
                                    + "Lnet/minecraft/client/renderer/RenderType;"
                                    + "Lnet/minecraft/world/level/block/SkullBlock$Type;Z)V",
                            shift = At.Shift.AFTER
                    )
            },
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

    @Unique
    private static Item stannum$resolveVoidForge() {
        Item cached = stannum$voidForgeItem;
        if (cached != null) {
            return cached;
        }
        RegistryObject<Item> holder = ModItems.VOID_FORGE;
        if (holder != null && holder.isPresent()) {
            cached = holder.get();
            stannum$voidForgeItem = cached;
        }
        return cached;
    }
}
