package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.GraveMonstrosityHeadBlockEntityRenderer;
import com.Polarice3.Goety.client.render.model.GraveMonstrosityHeadModel;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = GraveMonstrosityHeadBlockEntityRenderer.class, remap = false)
public abstract class GoetyRenderGraveMonstrosityHeadMixin {
    @Redirect(
            method = {"renderSkull", "renderItemSkull"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private static ModelPart stannum$cacheLayer(EntityModelSet modelSet, ModelLayerLocation layer) {
        return GoetyModelCache.beginBake(
                modelSet, layer, GraveMonstrosityHeadModel.class, 0, GraveMonstrosityHeadModel::new);
    }

    @Redirect(
            method = {"renderSkull", "renderItemSkull"},
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/GraveMonstrosityHeadModel;"
            ),
            remap = false
    )
    private static GraveMonstrosityHeadModel stannum$reuseModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, GraveMonstrosityHeadModel.class, GraveMonstrosityHeadModel::new);
    }
}
