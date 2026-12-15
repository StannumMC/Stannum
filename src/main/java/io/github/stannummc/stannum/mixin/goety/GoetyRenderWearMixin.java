package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.WearRenderer;
import com.Polarice3.Goety.client.render.model.DarkRobeModel;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = WearRenderer.class, remap = false)
public abstract class GoetyRenderWearMixin {
    @Redirect(
            method = "render(Lnet/minecraft/world/item/ItemStack;Ltop/theillusivec4/curios/api/SlotContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/entity/RenderLayerParent;Lnet/minecraft/client/renderer/MultiBufferSource;IFFFFFF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private ModelPart stannum$cacheRobeCapeLayer(EntityModelSet modelSet, ModelLayerLocation layer) {
        return GoetyModelCache.beginBake(modelSet, layer, DarkRobeModel.class, 1, DarkRobeModel::new);
    }

    @Redirect(
            method = "render(Lnet/minecraft/world/item/ItemStack;Ltop/theillusivec4/curios/api/SlotContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/entity/RenderLayerParent;Lnet/minecraft/client/renderer/MultiBufferSource;IFFFFFF)V",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/DarkRobeModel;"
            ),
            remap = false
    )
    private DarkRobeModel stannum$reuseRobeCapeModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, DarkRobeModel.class, DarkRobeModel::new);
    }
}
