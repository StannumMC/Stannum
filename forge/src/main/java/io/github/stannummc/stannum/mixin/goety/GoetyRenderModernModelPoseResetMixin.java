package io.github.stannummc.stannum.mixin.goety;

import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.stream.Stream;

@Pseudo
@Mixin(
        targets = {
                "com.Polarice3.Goety.client.render.model.EnchanterModel",
                "com.Polarice3.Goety.client.render.model.FlameConstructModel",
                "com.Polarice3.Goety.client.render.model.GraveMonstrosityModel",
                "com.Polarice3.Goety.client.render.model.ImperialGuardModel",
                "com.Polarice3.Goety.client.render.model.MasterFangModel",
                "com.Polarice3.Goety.client.render.model.RogueguardModel",
                "com.Polarice3.Goety.client.render.model.RoyalGuardModel"
        },
        remap = false
)
public abstract class GoetyRenderModernModelPoseResetMixin {
    @Redirect(
            method = "setupAnim",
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
