package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.client.render.model.AncientRemnantServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.AptrgangrServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.CindariaServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.ClawdianServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.DraugrNecromancerModel;
import com.Polarice3.goety_cataclysm.client.render.model.DraugrServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.EliteDraugrServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.FlareBombModel;
import com.Polarice3.goety_cataclysm.client.render.model.HippocamtusServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.IgnitedBerserkerServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.KobolediatorServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.NMServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.ProwlerServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.RoyalDraugrServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.StormSerpentModel;
import com.Polarice3.goety_cataclysm.client.render.model.SymbioctoServantModel;
import com.Polarice3.goety_cataclysm.client.render.model.UrchinkinServantModel;
import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.stream.Stream;

/**
 * Redirects {@link ModelPart#m_171331_()} ({@code getAllParts()}) in {@code setupAnim} / {@code m_6973_}
 * across all 17 {@code HierarchicalModel} subclasses in {@code Goety_Cataclysm} ({@code 1.6.4} - {@code 1.9.3})
 * to {@link ModelPartFastStream#reusableStream(ModelPart)}, eliminating recursive {@code flatMap}
 * stream allocations on every entity render.
 */
@Mixin(
        value = {
                AncientRemnantServantModel.class,
                AptrgangrServantModel.class,
                CindariaServantModel.class,
                ClawdianServantModel.class,
                DraugrNecromancerModel.class,
                DraugrServantModel.class,
                EliteDraugrServantModel.class,
                FlareBombModel.class,
                HippocamtusServantModel.class,
                IgnitedBerserkerServantModel.class,
                KobolediatorServantModel.class,
                NMServantModel.class,
                ProwlerServantModel.class,
                RoyalDraugrServantModel.class,
                StormSerpentModel.class,
                SymbioctoServantModel.class,
                UrchinkinServantModel.class
        },
        remap = false
)
public abstract class GoetyCataclysmModelPoseResetMixin {

    @Redirect(
            method = {"m_6973_*", "setupAnim*"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/ModelPart;m_171331_()Ljava/util/stream/Stream;"
            ),
            require = 0
    )
    private Stream<ModelPart> stannum$reuseFlattenedModelPartStream(ModelPart root) {
        return ModelPartFastStream.reusableStream(root);
    }
}
