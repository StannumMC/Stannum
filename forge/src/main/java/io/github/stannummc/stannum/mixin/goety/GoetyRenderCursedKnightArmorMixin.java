package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.model.CursedKnightArmorModel;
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
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(targets = "com.Polarice3.Goety.common.items.armor.CursedKnightArmor$1", remap = false)
public abstract class GoetyRenderCursedKnightArmorMixin {
    // Newer Goety bakes a different model before entering the legacy armor branch.
    @Redirect(
            method = "getHumanoidArmorModel",
            slice = @Slice(from = @At(value = "FIELD",
                    target = "Lcom/Polarice3/Goety/client/render/ModModelLayer;CURSED_KNIGHT_ARMOR_INNER:Lnet/minecraft/client/model/geom/ModelLayerLocation;")),
            at = @At(
                    value = "INVOKE",
                    ordinal = 0,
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
                modelSet, layer, CursedKnightArmorModel.class, slot.ordinal(), CursedKnightArmorModel::new);
    }

    @Redirect(
            method = "getHumanoidArmorModel",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/CursedKnightArmorModel;"
            ),
            remap = false
    )
    private CursedKnightArmorModel stannum$reuseModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, CursedKnightArmorModel.class, CursedKnightArmorModel::new);
    }
}
