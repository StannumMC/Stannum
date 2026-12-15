package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.TallSkullBlockEntityRenderer;
import com.Polarice3.Goety.client.render.model.TallSkullModel;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TallSkullBlockEntityRenderer.class, remap = false)
public abstract class GoetyRenderTallSkullMixin {
    @Redirect(
            method = "renderSkull",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private static ModelPart stannum$cacheLayer(EntityModelSet modelSet, ModelLayerLocation layer) {
        return GoetyModelCache.beginBake(modelSet, layer, TallSkullModel.class, 0, TallSkullModel::new);
    }

    @Redirect(
            method = "renderSkull",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/TallSkullModel;"
            ),
            remap = false
    )
    private static TallSkullModel stannum$reuseModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, TallSkullModel.class, TallSkullModel::new);
    }
}
