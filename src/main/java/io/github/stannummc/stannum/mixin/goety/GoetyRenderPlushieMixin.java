package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.PlushieBlockEntityRenderer;
import com.Polarice3.Goety.client.render.model.PlushieModel;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PlushieBlockEntityRenderer.class, remap = false)
public abstract class GoetyRenderPlushieMixin {
    @Redirect(
            method = {"renderPlushie", "renderItemPlushie"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private static ModelPart stannum$cacheLayer(EntityModelSet modelSet, ModelLayerLocation layer) {
        return GoetyModelCache.beginBake(modelSet, layer, PlushieModel.class, 0, PlushieModel::new);
    }

    @Redirect(
            method = {"renderPlushie", "renderItemPlushie"},
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/PlushieModel;"
            ),
            remap = false
    )
    private static PlushieModel stannum$reuseModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, PlushieModel.class, PlushieModel::new);
    }

    @Inject(method = "getTexture", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$fastPlushieTexture(
            BlockState blockState, CallbackInfoReturnable<ResourceLocation> cir) {
        if (GoetyModelCache.ENABLED && !GoetyModelCache.isComputingPlushieTexture()) {
            cir.setReturnValue(
                    GoetyModelCache.getPlushieTextureCached(blockState, PlushieBlockEntityRenderer::getTexture));
        }
    }
}
