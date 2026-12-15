package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.model.BlackIronArmorModel;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.Polarice3.Goety.common.items.armor.BlackIronArmor$1", remap = false)
public abstract class GoetyRenderBlackIronArmorMixin {
    @Redirect(
            method = "getHumanoidArmorModel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private ModelPart stannum$cacheLayer(
            EntityModelSet modelSet,
            ModelLayerLocation layer,
            LivingEntity entity,
            ItemStack stack,
            EquipmentSlot slot) {
        return GoetyModelCache.beginBake(
                modelSet, layer, BlackIronArmorModel.class, slot.ordinal(), BlackIronArmorModel::new);
    }

    @Redirect(
            method = "getHumanoidArmorModel",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/BlackIronArmorModel;"
            ),
            remap = false
    )
    private BlackIronArmorModel stannum$reuseModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, BlackIronArmorModel.class, BlackIronArmorModel::new);
    }
}
