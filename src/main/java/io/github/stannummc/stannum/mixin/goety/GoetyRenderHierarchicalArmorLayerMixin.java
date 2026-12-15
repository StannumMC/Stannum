package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.layer.HierarchicalArmor;
import com.Polarice3.Goety.client.render.layer.HierarchicalArmorLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;

@Mixin(value = HierarchicalArmorLayer.class, remap = false)
public abstract class GoetyRenderHierarchicalArmorLayerMixin {
    @Redirect(
            method = "getArmorResource",
            at = @At(
                    value = "NEW",
                    target = "(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"
            ),
            remap = false
    )
    private static ResourceLocation stannum$memoizeArmorResource(String location) {
        if (GoetyModelCache.ENABLED) {
            return GoetyModelCache.parseArmorResource(location);
        }
        return new ResourceLocation(location);
    }

    @Redirect(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/client/render/layer/HierarchicalArmor;headPartArmors()Ljava/lang/Iterable;",
                    ordinal = 1
            ),
            remap = false
    )
    private Iterable<ModelPart> stannum$skipEmptyHelmetItemRender(
            HierarchicalArmor armor,
            PoseStack matrixStack,
            MultiBufferSource buffer,
            int packedLight,
            LivingEntity entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        if (GoetyModelCache.ENABLED && entity.m_6844_(EquipmentSlot.HEAD).m_41619_()) {
            return Collections.emptyList();
        }
        return armor.headPartArmors();
    }
}
