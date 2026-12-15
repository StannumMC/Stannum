package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.model.BroodMotherModel;
import com.Polarice3.Goety.client.render.model.IceBouquetModel;
import com.Polarice3.Goety.client.render.model.ModSpiderModel;
import com.Polarice3.Goety.client.render.model.PrisonerModel;
import com.Polarice3.Goety.client.render.model.SpiderEggModel;
import com.Polarice3.Goety.client.render.model.WebSpiderModel;
import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.stream.Stream;

@Mixin(
        value = {
                BroodMotherModel.class,
                IceBouquetModel.class,
                ModSpiderModel.class,
                PrisonerModel.class,
                SpiderEggModel.class,
                WebSpiderModel.class
        },
        remap = false
)
public abstract class GoetyRenderEntityModelPoseResetMixin {
    @Redirect(
            method = "m_6973_(Lnet/minecraft/world/entity/Entity;FFFFF)V",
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
