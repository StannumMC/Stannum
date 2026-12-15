package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.model.SkeletonWolfModel;
import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.stream.Stream;

@Mixin(value = SkeletonWolfModel.class, remap = false)
public abstract class GoetyRenderSkeletonWolfPoseResetMixin {
    @Redirect(
            method = "prepareMobModel(Lcom/Polarice3/Goety/common/entities/ally/undead/skeleton/SkeletonWolf;FFF)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/ModelPart;m_171331_()Ljava/util/stream/Stream;"
            ),
            remap = false
    )
    private Stream<ModelPart> stannum$reusablePartsStream(ModelPart part) {
        return ModelPartFastStream.reusableStream(part);
    }
}
